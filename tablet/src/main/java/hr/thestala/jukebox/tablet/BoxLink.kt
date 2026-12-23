package hr.thestala.jukebox.tablet

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import hr.thestala.jukebox.shared.Remote
import hr.thestala.jukebox.shared.RemoteLyrics
import hr.thestala.jukebox.shared.RemoteState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * Veza tableta s Jukeboxom: sam pronađe box na lokalnoj mreži (UDP beacon, NSD/mDNS
 * ili zadnja poznata adresa), spoji se i prima stanje. Kad veza pukne, ponovno se spaja.
 */
class BoxLink(private val ctx: Context, private val scope: CoroutineScope) {

    enum class Status { SEARCHING, CONNECTING, CONNECTED }

    data class Ui(
        val status: Status = Status.SEARCHING,
        /** adresa na koju se spaja / je spojen */
        val host: String? = null,
        val boxName: String? = null,
        val state: RemoteState? = null,
        /** SystemClock.elapsedRealtime() kad je [state] stiglo */
        val stateAt: Long = 0L,
        val lyrics: RemoteLyrics? = null,
        /** veza je bila uspostavljena pa je pukla (za poruku na ekranu) */
        val lost: Boolean = false,
        val attempts: Int = 0,
    )

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui

    private val prefs = ctx.getSharedPreferences("jukebox_ekran", Context.MODE_PRIVATE)

    /** "host:port" -> kad je zadnji put viđen (beacon ili NSD) */
    private val seen = ConcurrentHashMap<String, Long>()
    private val names = ConcurrentHashMap<String, String>()

    @Volatile private var running = false
    @Volatile private var socket: Socket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var nsdListener: NsdManager.DiscoveryListener? = null
    private var resolving = false

    /** Adresa upisana za ovo pokretanje (npr. iz CI-ja); ima prednost pred spremljenom. */
    @Volatile var sessionHost: String? = null

    var manualHost: String
        get() = prefs.getString("manual_host", "") ?: ""
        set(v) {
            prefs.edit().putString("manual_host", v.trim()).apply()
            reconnect()
        }

    private val lastHost: String get() = prefs.getString("last_host", "") ?: ""

    private val clipBg = mutableStateOf(prefs.getBoolean("clip_background", true))

    /** Pozadina ekrana "Sada svira": isječci spota (true) ili zamućena naslovnica. */
    var clipBackground: Boolean
        get() = clipBg.value
        set(v) {
            clipBg.value = v
            prefs.edit().putBoolean("clip_background", v).apply()
        }

    fun start() {
        if (running) return
        running = true
        runCatching {
            val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicastLock = wm.createMulticastLock("jukebox-ekran").apply { setReferenceCounted(false); acquire() }
        }
        thread(name = "ekran-beacon", isDaemon = true) { beaconLoop() }
        startNsd()
        scope.launch(Dispatchers.IO) { connectLoop() }
    }

    fun stop() {
        running = false
        runCatching { socket?.close() }
        stopNsd()
        runCatching { multicastLock?.release() }
    }

    /** Prekini trenutnu vezu i odmah traži ponovno (npr. nakon promjene adrese). */
    fun reconnect() {
        runCatching { socket?.close() }
    }

    // ------------------------------------------------------------------ spajanje

    private fun parse(hp: String): Pair<String, Int> {
        val i = hp.lastIndexOf(':')
        if (i > 0) {
            val port = hp.substring(i + 1).toIntOrNull()
            if (port != null) return hp.substring(0, i) to port
        }
        return hp to Remote.TCP_PORT
    }

    private fun pickTarget(attempt: Int): String? {
        sessionHost?.takeIf { it.isNotBlank() }?.let { return it }
        manualHost.takeIf { it.isNotBlank() }?.let { return it }
        val now = SystemClock.elapsedRealtime()
        val fresh = seen.entries.filter { now - it.value < 15_000 }.maxByOrNull { it.value }?.key
        if (fresh != null) return fresh
        // dok beacon ne stigne, povremeno probaj zadnju poznatu adresu
        return lastHost.takeIf { it.isNotBlank() && attempt % 3 == 0 }
    }

    private suspend fun connectLoop() {
        var attempt = 0
        while (scope.isActive && running) {
            val target = pickTarget(attempt)
            if (target == null) {
                _ui.update { it.copy(status = Status.SEARCHING, host = null) }
                attempt++
                delay(1000)
                continue
            }
            val (host, port) = parse(target)
            _ui.update { it.copy(status = Status.CONNECTING, host = host, attempts = attempt) }
            var connected = false
            try {
                Socket().use { s ->
                    socket = s
                    s.connect(InetSocketAddress(host, port), 4000)
                    s.soTimeout = 30_000 // box šalje "ping" svakih 10 s
                    s.tcpNoDelay = true
                    connected = true
                    attempt = 0
                    prefs.edit().putString("last_host", "$host:$port").apply()
                    Log.i(TAG, "spojen na $host:$port")
                    _ui.update { it.copy(status = Status.CONNECTED, host = host, boxName = names["$host:$port"] ?: it.boxName, lost = false) }
                    val reader = s.getInputStream().bufferedReader(Charsets.UTF_8)
                    while (running) {
                        val line = reader.readLine() ?: break
                        handle(line)
                    }
                }
            } catch (e: Exception) {
                if (!connected) Log.i(TAG, "spajanje na $host:$port nije uspjelo: $e")
            } finally {
                socket = null
            }
            if (connected) {
                Log.i(TAG, "veza s boxom prekinuta")
                _ui.update { it.copy(status = Status.SEARCHING, lost = true) }
            } else {
                seen.remove(target)
            }
            attempt++
            delay(if (connected) 500L else (attempt.coerceAtMost(5) * 1000L))
        }
    }

    private fun handle(line: String) {
        val obj = runCatching { Remote.json.parseToJsonElement(line) as? JsonObject }.getOrNull() ?: return
        when (runCatching { obj["t"]?.jsonPrimitive?.content }.getOrNull()) {
            "state" -> {
                val st = runCatching { Remote.json.decodeFromJsonElement(RemoteState.serializer(), obj) }.getOrNull() ?: return
                _ui.update { it.copy(state = st, stateAt = SystemClock.elapsedRealtime(), boxName = st.box) }
            }
            "lyrics" -> {
                val l = runCatching { Remote.json.decodeFromJsonElement(RemoteLyrics.serializer(), obj) }.getOrNull() ?: return
                _ui.update { it.copy(lyrics = l) }
            }
        }
    }

    // ------------------------------------------------------------------ pronalaženje

    private fun beaconLoop() {
        while (running) {
            try {
                DatagramSocket(null).use { ds ->
                    ds.reuseAddress = true
                    ds.broadcast = true
                    ds.bind(InetSocketAddress(Remote.BEACON_PORT))
                    val buf = ByteArray(512)
                    while (running) {
                        val p = DatagramPacket(buf, buf.size)
                        ds.receive(p)
                        val msg = String(p.data, 0, p.length, Charsets.UTF_8)
                        val (port, name) = Remote.parseBeacon(msg) ?: continue
                        val host = p.address?.hostAddress ?: continue
                        val key = "$host:$port"
                        if (!seen.containsKey(key)) Log.i(TAG, "beacon: $name na $key")
                        seen[key] = SystemClock.elapsedRealtime()
                        names[key] = name
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "beacon: $e")
                runCatching { Thread.sleep(2000) }
            }
        }
    }

    private fun startNsd() {
        val mgr = ctx.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { Log.w(TAG, "NSD: greška $errorCode") }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(si: NsdServiceInfo) {}
            override fun onServiceFound(si: NsdServiceInfo) {
                if (!si.serviceType.contains("_jukebox")) return
                resolve(mgr, si)
            }
        }
        nsdListener = l
        runCatching { mgr.discoverServices(Remote.NSD_TYPE, NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { Log.w(TAG, "NSD: $it") }
    }

    @Suppress("DEPRECATION")
    private fun resolve(mgr: NsdManager, si: NsdServiceInfo) {
        if (resolving) return
        resolving = true
        runCatching {
            mgr.resolveService(
                si,
                object : NsdManager.ResolveListener {
                    override fun onResolveFailed(s: NsdServiceInfo, errorCode: Int) { resolving = false }
                    override fun onServiceResolved(s: NsdServiceInfo) {
                        resolving = false
                        val host = s.host?.hostAddress ?: return
                        val key = "$host:${s.port}"
                        if (!seen.containsKey(key)) Log.i(TAG, "NSD: ${s.serviceName} na $key")
                        seen[key] = SystemClock.elapsedRealtime()
                        names[key] = s.serviceName
                    }
                },
            )
        }.onFailure { resolving = false }
    }

    private fun stopNsd() {
        val mgr = ctx.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdListener?.let { runCatching { mgr.stopServiceDiscovery(it) } }
        nsdListener = null
    }

    companion object {
        const val TAG = "JukeboxEkran"
    }
}
