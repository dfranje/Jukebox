package hr.thestala.jukebox.shared

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/** Opis zadnjeg builda: version.json u izdanju "jukebox-latest" (izrađuje ga GitHub Actions). */
@Serializable
data class ReleaseInfo(
    val versionCode: Int,
    val versionName: String = "",
    val commit: String = "",
    /** po nazivu paketa (hr.thestala.jukebox, hr.thestala.jukebox.tablet) */
    val apks: Map<String, ApkInfo> = emptyMap(),
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): ReleaseInfo = json.decodeFromString(serializer(), text)
    }
}

@Serializable
data class ApkInfo(val file: String, val sha256: String, val size: Long = 0)

/**
 * Nadogradnja s GitHuba: povremeno provjeri version.json u izdanju "jukebox-latest",
 * preuzme APK ove aplikacije, provjeri SHA-256 i instalira ga.
 *
 * Instalacija: Android 12+ dopušta aplikaciji da tiho nadogradi samu sebe
 * (PackageInstaller, USER_ACTION_NOT_REQUIRED). Na starijim Androidima tiho ide
 * samo preko roota ([rootInstall]); inače Android pokaže svoj prozor "Instaliraj".
 * Android sam provjerava da je nova verzija potpisana istim ključem.
 */
class Updater(
    context: Context,
    private val scope: CoroutineScope,
    /** BuildConfig.VERSION_CODE aplikacije */
    val currentVersion: Int,
    /** koliko dugo [canAutoInstall] mora biti istina prije automatske instalacije */
    private val quietMs: Long,
    /** smije li se nadogradnja sada sama instalirati (npr. na boxu: glazba ne svira) */
    private val canAutoInstall: () -> Boolean = { true },
    /** tiha instalacija preko roota; true ako je uspjela (proces se obično ugasi prije toga) */
    private val rootInstall: (suspend (File) -> Boolean)? = null,
    private val onMessage: (String) -> Unit = {},
) {
    enum class Phase { IDLE, CHECKING, UP_TO_DATE, DOWNLOADING, READY, INSTALLING, ERROR }

    data class Status(
        val phase: Phase = Phase.IDLE,
        /** zadnja verzija na GitHubu (npr. "1.0.27") */
        val latestName: String? = null,
        val progress: Float = 0f,
        val error: String? = null,
        /** System.currentTimeMillis() zadnje provjere */
        val checkedAt: Long = 0L,
    )

    private val ctx = context.applicationContext
    private val pkg = ctx.packageName
    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status

    /** automatska provjera i instalacija (ručno "Provjeri" i "Instaliraj" rade uvijek) */
    @Volatile var auto: Boolean = true

    private var ready: Pair<ReleaseInfo, File>? = null
    /** verzija čiju je instalaciju korisnik otkazao ili koja nije uspjela: ne nudi je sama ponovno */
    private var skipAutoVersion = -1
    private var loop: Job? = null
    private var work: Job? = null
    private var registered = false

    val currentName: String get() = runCatching {
        ctx.packageManager.getPackageInfo(pkg, 0).versionName
    }.getOrNull() ?: currentVersion.toString()

    fun start() {
        if (loop != null) return
        registerReceiver()
        loop = scope.launch {
            delay(FIRST_CHECK_MS)
            var nextCheck = 0L
            var quietSince = 0L
            while (isActive) {
                val now = System.currentTimeMillis()
                if (auto && now >= nextCheck && work?.isActive != true) {
                    // kroz [work], da se ne preklopi s ručnom provjerom
                    scope.launch { check() }.also { work = it }.join()
                    nextCheck = System.currentTimeMillis() + if (_status.value.phase == Phase.ERROR) RETRY_MS else CHECK_EVERY_MS
                }
                // instalacija je zapela (npr. prozor "Instaliraj" se nije pojavio): vrati se na "preuzeto"
                if (_status.value.phase == Phase.INSTALLING && installStartedAt > 0 && now - installStartedAt > INSTALL_TIMEOUT_MS) {
                    installStartedAt = 0L
                    skipAutoVersion = installingVersion
                    _status.update { it.copy(phase = Phase.READY, error = "Instalacija nije dovršena") }
                }
                val r = ready
                if (auto && r != null && _status.value.phase == Phase.READY && r.first.versionCode != skipAutoVersion &&
                    work?.isActive != true
                ) {
                    if (canAutoInstall()) {
                        if (quietSince == 0L) quietSince = now
                        if (now - quietSince >= quietMs) {
                            quietSince = 0L
                            scope.launch { install() }.also { work = it }.join()
                        }
                    } else {
                        quietSince = 0L
                    }
                }
                delay(TICK_MS)
            }
        }
    }

    fun stop() {
        loop?.cancel(); loop = null
        work?.cancel()
        if (registered) runCatching { ctx.unregisterReceiver(receiver) }
        registered = false
    }

    /** Ručna provjera (i preuzimanje); s [installAfter] odmah i instalira. */
    fun checkNow(installAfter: Boolean = false) {
        if (work?.isActive == true) return
        work = scope.launch {
            check()
            if (installAfter && ready != null) install()
        }
    }

    /** Ručna instalacija preuzete verzije (ako je nema, prvo provjeri i preuzmi). */
    fun installNow() {
        if (work?.isActive == true) return
        work = scope.launch {
            if (ready == null) check()
            if (ready != null) install()
        }
    }

    /** Treba li korisnik Jukeboxu dopustiti instaliranje aplikacija (Android 8+). */
    fun needsInstallPermission(): Boolean =
        Build.VERSION.SDK_INT >= 26 && !runCatching { ctx.packageManager.canRequestPackageInstalls() }.getOrDefault(true)

    fun openInstallPermission() {
        val i = if (Build.VERSION.SDK_INT >= 26) {
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$pkg"))
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
        for (intent in listOf(i, Intent(Settings.ACTION_SECURITY_SETTINGS), Intent(Settings.ACTION_SETTINGS))) {
            if (runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
        }
    }

    // ------------------------------------------------------------------ provjera i preuzimanje

    private suspend fun check() {
        _status.update { it.copy(phase = Phase.CHECKING, error = null) }
        val info = try {
            fetchInfo()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail("Provjera nije uspjela (${reason(e)})")
            return
        }
        val now = System.currentTimeMillis()
        val apk = info?.apks?.get(pkg)
        if (info == null || apk == null || info.versionCode <= currentVersion) {
            ready = null
            _status.value = Status(Phase.UP_TO_DATE, info?.versionName, checkedAt = now)
            return
        }
        ready?.let { (r, f) ->
            if (r.versionCode == info.versionCode && f.exists()) {
                _status.value = Status(Phase.READY, r.versionName, checkedAt = now)
                return
            }
        }
        _status.value = Status(Phase.DOWNLOADING, info.versionName, checkedAt = now)
        val file = try {
            download(apk)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail("Preuzimanje nije uspjelo (${reason(e)})")
            return
        }
        ready = info to file
        _status.value = Status(Phase.READY, info.versionName, checkedAt = now)
        onMessage("Preuzeta je nova verzija ${info.versionName}")
    }

    private suspend fun fetchInfo(): ReleaseInfo? = withContext(Dispatchers.IO) {
        val c = open(BASE_URL + "version.json")
        try {
            when (c.responseCode) {
                200 -> ReleaseInfo.parse(c.inputStream.bufferedReader().use { it.readText() })
                // izdanje se upravo objavljuje (staro je obrisano, novo još nije gotovo)
                404 -> null
                else -> throw IOException("HTTP ${c.responseCode}")
            }
        } finally {
            c.disconnect()
        }
    }

    private suspend fun download(apk: ApkInfo): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "update").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val part = File(dir, apk.file + ".part")
        val c = open(BASE_URL + apk.file)
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val total = apk.size.takeIf { it > 0 } ?: c.contentLength.toLong()
            val md = MessageDigest.getInstance("SHA-256")
            var done = 0L
            var lastReport = 0L
            c.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        md.update(buf, 0, n)
                        done += n
                        if (total > 0 && done - lastReport > 256 * 1024) {
                            lastReport = done
                            val p = (done.toFloat() / total).coerceIn(0f, 1f)
                            _status.update { it.copy(progress = p) }
                        }
                    }
                }
            }
            val sha = md.digest().joinToString("") { "%02x".format(it) }
            if (!sha.equals(apk.sha256, ignoreCase = true)) {
                part.delete()
                throw IOException("datoteka nije ispravna (SHA-256)")
            }
            val f = File(dir, apk.file)
            if (!part.renameTo(f)) throw IOException("ne mogu spremiti datoteku")
            f
        } finally {
            c.disconnect()
        }
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("User-Agent", "Jukebox/1.0 (Android)")
            setRequestProperty("Cache-Control", "no-cache")
            // stariji Androidi nemaju sve GitHubove korijenske certifikate
            if (this is HttpsURLConnection) sslSocketFactory = UpdateTls.socketFactory
        }

    // ------------------------------------------------------------------ instalacija

    private suspend fun install() {
        val (info, file) = ready ?: return
        if (!file.exists()) {
            ready = null
            _status.update { it.copy(phase = Phase.IDLE) }
            return
        }
        _status.update { it.copy(phase = Phase.INSTALLING, error = null) }
        installStartedAt = System.currentTimeMillis()
        installingVersion = info.versionCode
        onMessage("Instaliram verziju ${info.versionName} — aplikacija će se sama ponovno pokrenuti")
        delay(2500) // da se poruka stigne vidjeti
        // Android 12+ tiho nadograđuje aplikaciju koja nadograđuje samu sebe; prije toga tiho samo root
        if (Build.VERSION.SDK_INT < 31 && rootInstall != null) {
            val ok = try {
                rootInstall.invoke(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            if (ok) return
            Log.i(TAG, "root instalacija nije uspjela, ide preko PackageInstallera")
        }
        try {
            sessionInstall(file, info)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            skipAutoVersion = info.versionCode
            fail("Instalacija nije uspjela (${e.message ?: e.javaClass.simpleName})")
        }
    }

    private var installingVersion = -1
    private var installStartedAt = 0L

    private suspend fun sessionInstall(file: File, info: ReleaseInfo) = withContext(Dispatchers.IO) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(pkg)
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installingVersion = info.versionCode
        installer.openSession(id).use { s ->
            s.openWrite("update.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                s.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getBroadcast(ctx, id, Intent(actionStatus).setPackage(pkg), flags)
            s.commit(pi.intentSender)
        }
    }

    private val actionStatus = "$pkg.UPDATE_STATUS"

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val st = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
            Log.i(TAG, "instalacija: status $st $msg")
            when (st) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    // Android traži potvrdu: pokaži njegov prozor "Instaliraj"
                    @Suppress("DEPRECATION")
                    val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    if (confirm == null || runCatching { ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) {
                        skipAutoVersion = installingVersion
                        fail("Android nije otvorio prozor za instalaciju")
                    }
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    ready = null
                    _status.update { it.copy(phase = Phase.UP_TO_DATE) }
                }
                PackageInstaller.STATUS_FAILURE_ABORTED -> {
                    // korisnik je otkazao: ne nudi istu verziju sama ponovno (ručno se može)
                    skipAutoVersion = installingVersion
                    _status.update { it.copy(phase = Phase.READY, error = "Instalacija je otkazana") }
                }
                else -> {
                    skipAutoVersion = installingVersion
                    fail(failureText(st, msg))
                }
            }
        }
    }

    private fun failureText(st: Int, msg: String?): String = when (st) {
        PackageInstaller.STATUS_FAILURE_CONFLICT ->
            "Nova verzija je potpisana drugim ključem. Deinstaliraj aplikaciju i instaliraj je ručno (samo ovaj put)."
        PackageInstaller.STATUS_FAILURE_STORAGE -> "Nema dovoljno mjesta za instalaciju."
        PackageInstaller.STATUS_FAILURE_BLOCKED -> "Box ne dopušta instalaciju (dopusti instaliranje aplikacija)."
        PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "Nova verzija ne odgovara ovom uređaju."
        else -> "Instalacija nije uspjela" + (msg?.let { " ($it)" } ?: "")
    }

    private fun registerReceiver() {
        if (registered) return
        ContextCompat.registerReceiver(ctx, receiver, IntentFilter(actionStatus), ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = true
    }

    /** Razumljiv razlog greške u mreži (umjesto Javine poruke). */
    private fun reason(e: Exception): String {
        val chain = generateSequence(e as Throwable) { it.cause }.take(6).toList()
        return when {
            chain.any { it is java.net.UnknownHostException } -> "nema interneta ili GitHub nije dostupan"
            chain.any { it is java.net.SocketTimeoutException || it is java.net.ConnectException } -> "GitHub ne odgovara"
            chain.any { it is java.security.cert.CertificateExpiredException || it is java.security.cert.CertificateNotYetValidException } ->
                "provjeri datum i vrijeme na uređaju"
            chain.any { it is javax.net.ssl.SSLException || it is java.security.cert.CertificateException } ->
                "sigurna veza s GitHubom nije uspjela: " + (chain.last().message ?: chain.last().javaClass.simpleName).take(90)
            else -> e.message ?: e.javaClass.simpleName
        }
    }

    private fun fail(text: String) {
        Log.w(TAG, text)
        _status.update { it.copy(phase = Phase.ERROR, error = text) }
    }

    companion object {
        const val TAG = "JukeboxUpdate"
        const val BASE_URL = "https://github.com/dfranje/Jukebox/releases/download/jukebox-latest/"
        private const val FIRST_CHECK_MS = 30_000L
        private const val CHECK_EVERY_MS = 60 * 60_000L
        private const val RETRY_MS = 20 * 60_000L
        private const val TICK_MS = 30_000L
        private const val INSTALL_TIMEOUT_MS = 10 * 60_000L
    }
}

/**
 * Nakon nadogradnje Android ugasi aplikaciju; ovo je ponovno otvori
 * (kao početni zaslon to Android ionako napravi sam).
 */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val launch = c.packageManager.getLaunchIntentForPackage(c.packageName)
            ?: c.packageManager.getLeanbackLaunchIntentForPackage(c.packageName)
            ?: return
        runCatching { c.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
