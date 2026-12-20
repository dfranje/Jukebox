package hr.thestala.jukebox.shared

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * Ponovno otvaranje aplikacije nakon nadogradnje.
 *
 * Dok Android mijenja aplikaciju, ugasi je. Ako je ona početni zaslon, za to vrijeme otvori
 * drugi (stari) launcher i na njemu ostane. Zato aplikacija na MY_PACKAGE_REPLACED sama sebe
 * ponovno otvori: kao početni zaslon (isto kao tipka Home) ili, ako nije početni zaslon,
 * samo nakon nadogradnje koju je pokrenula sama ([mark]).
 *
 * Android 10+ aplikaciji u pozadini ne da otvoriti ekran, osim uz dopuštenje
 * "Prikaz iznad drugih aplikacija" (SYSTEM_ALERT_WINDOW): vidi [needsPermission].
 */
object UpdateRelaunch {
    private const val TAG = "JukeboxUpdate"
    private const val MARKER = "update-relaunch"
    private const val MAX_AGE_MS = 30 * 60_000L

    /** Nadogradnju je pokrenula aplikacija sama (zapisuje se tik prije instalacije). */
    fun mark(ctx: Context) {
        runCatching { File(ctx.filesDir, MARKER).writeText(System.currentTimeMillis().toString()) }
    }

    /** Instalacija nije uspjela ili je otkazana. */
    fun clear(ctx: Context) {
        runCatching { File(ctx.filesDir, MARKER).delete() }
    }

    private fun takeMark(ctx: Context): Boolean {
        val f = File(ctx.filesDir, MARKER)
        val at = runCatching { f.readText().trim().toLong() }.getOrNull()
        runCatching { f.delete() }
        if (at == null) return false
        return System.currentTimeMillis() - at in 0..MAX_AGE_MS
    }

    /** Android 10+ bez dopuštenja "Prikaz iznad drugih aplikacija": nakon nadogradnje se ne može sama otvoriti. */
    fun needsPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT >= 29 && !runCatching { Settings.canDrawOverlays(ctx) }.getOrDefault(true)

    /** Otvori Androidove postavke za to dopuštenje; false ako ih ovaj uređaj nema. */
    fun openPermission(ctx: Context): Boolean {
        val uri = Uri.parse("package:${ctx.packageName}")
        val intents = listOf(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, uri),
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri),
        )
        // bez resolveActivity: Android 11+ aplikaciji ne pokaže sve sistemske aplikacije
        return intents.any { i -> runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }

    /** Čime se aplikacija ponovno otvori; null = ne otvaraj (npr. ručna instalacija, a nije početni zaslon). */
    private fun relaunchIntent(ctx: Context, ownUpdate: Boolean): Intent? {
        if (Launcher.isDefaultHome(ctx)) {
            // kao tipka Home: otvori se kao početni zaslon, ne kao obična aplikacija
            return Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(ctx.packageName)
        }
        if (!ownUpdate) return null
        val pm = ctx.packageManager
        return pm.getLaunchIntentForPackage(ctx.packageName) ?: pm.getLeanbackLaunchIntentForPackage(ctx.packageName)
    }

    /** Je li neki ekran aplikacije upravo na zaslonu. */
    fun isInForeground(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        runCatching { ActivityManager.getMyMemoryState(info) }
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    /**
     * Na MY_PACKAGE_REPLACED: ponovno otvori aplikaciju. Ako Android to ne dopusti,
     * pozove [fallback] (na boxu: root) s intentom koji je trebao proći.
     */
    suspend fun relaunch(ctx: Context, fallback: (suspend (Intent) -> Unit)? = null) {
        val intent = relaunchIntent(ctx, takeMark(ctx)) ?: return
        // stari launcher se upravo otvara: pričekaj ga, inače on završi preko Jukeboxa
        delay(1_500)
        if (isInForeground()) return
        val started = runCatching { ctx.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        delay(3_000)
        if (isInForeground()) return
        Log.i(TAG, "ponovno otvaranje nakon nadogradnje: Android ga nije dopustio (pokrenuto=$started)")
        fallback?.invoke(intent)
    }

    /** Za [BroadcastReceiver]: [relaunch] u pozadini, a receiver ostane živ dok ne završi. */
    fun relaunchAsync(receiver: BroadcastReceiver, ctx: Context, fallback: (suspend (Intent) -> Unit)? = null) {
        val pending = receiver.goAsync()
        val app = ctx.applicationContext
        CoroutineScope(Dispatchers.Main).launch {
            try {
                relaunch(app, fallback)
            } catch (e: Exception) {
                Log.w(TAG, "ponovno otvaranje: $e")
            } finally {
                pending.finish()
            }
        }
    }
}

/** Tablet: nakon nadogradnje se aplikacija sama ponovno otvori (vidi [UpdateRelaunch]). */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        UpdateRelaunch.relaunchAsync(this, c)
    }
}
