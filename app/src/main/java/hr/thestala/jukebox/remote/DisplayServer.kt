package hr.thestala.jukebox.remote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import hr.thestala.jukebox.core.yt.VideoClips
import hr.thestala.jukebox.data.Store
import hr.thestala.jukebox.player.LyricsService
import hr.thestala.jukebox.player.PlaybackManager
import hr.thestala.jukebox.shared.ClipSegment
import hr.thestala.jukebox.shared.Remote
import hr.thestala.jukebox.shared.RemoteClips
import hr.thestala.jukebox.shared.RemoteLyrics
import hr.thestala.jukebox.shared.RemoteState
import hr.thestala.jukebox.shared.RemoteTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Box -> tablet (Jukebox Ekran) na lokalnoj mreži.
 *
 *  - NSD/mDNS usluga "_jukebox._tcp" i UDP beacon svake 2 s (tablet sam pronađe box)
 *  - TCP: svakom spojenom tabletu šalje stanje (što svira, pozicija, je li otvoren tekst) i tekst pjesme
 *
 * Tablet ništa ne šalje i ne može ništa promijeniti — samo prikazuje.
 */
class DisplayServer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val player: PlaybackManager,
    private val lyricsSvc: LyricsService,
    private val store: Store,
    /** isječci spota za pozadinu na tabletu */
    private val videoClips: VideoClips,
) {
    private val clients = CopyOnWriteArrayList<Client>()
    private val _clientCount = MutableStateFlow(0)
    /** Broj spojenih tableta. */
    val clientCount: StateFlow<Int> = _clientCount

    @Volatile private var running = false
    /** Raste pri svakom pokretanju: niti prethodnog pokretanja tada same završe. */
    @Volatile private var generation = 0
    @Volatile private var lastStateJson: String? = null
    @Volatile private var lastLyricsJson: String? = null
    private var server: ServerSocket? = null
    private var pushJob: Job? = null
    private var clipsJob: Job? = null
    /** pjesma za koju se traže / su nađeni isječci spota */
    @Volatile private var clipsFor: String? = null
    @Volatile private var clips: RemoteClips? = null
    private var nsdListener: NsdManager.RegistrationListener? = null

    fun bind() {
        // tekst otvoren samo za tablet, a tableta više nema (ugašen, izvan mreže): zatvori ga,
        // da gumb na boxu opet normalno otvara tekst
        scope.launch {
            clientCount.collectLatest { n ->
                if (n == 0 && lyricsSvc.onlyOnTablet.value) {
                    delay(TABLET_GONE_MS)
                    if (lyricsSvc.open.value && lyricsSvc.onlyOnTablet.value) lyricsSvc.setOpen(false)
                }
            }
        }
        scope.launch {
            store.settings.map { it.tabletDisplay to it.boxName }.distinctUntilChanged().collect { (on, _) ->
                stop()
                if (on) start()
            }
        }
    }

    private fun start() {
        if (running) return
        running = true
        val g = ++generation
        thread(name = "jukebox-display", isDaemon = true) { acceptLoop(g) }
        thread(name = "jukebox-beacon", isDaemon = true) { beaconLoop(g) }
        registerNsd()
        pushJob = scope.launch { pushLoop() }
        Log.i(TAG, "tablet zaslon: poslužitelj na portu ${Remote.TCP_PORT}, adrese ${localAddresses()}")
    }

    private fun stop() {
        if (!running) return
        running = false
        pushJob?.cancel()
        runCatching { server?.close() }
        server = null
        clients.forEach { it.close() }
        unregisterNsd()
    }

    // ------------------------------------------------------------------ stanje

    private suspend fun pushLoop() {
        var lastKey: String? = null
        var lastSent = 0L
        var lastLyrics: Any? = null
        while (scope.isActive && running) {
            // tekst pjesme (šalje se samo kad se promijeni)
            val lyr = lyricsSvc.lyrics.value
            if (lyr !== lastLyrics) {
                lastLyrics = lyr
                if (lyr != null) {
                    val j = Remote.json.encodeToString(
                        RemoteLyrics.serializer(),
                        RemoteLyrics(key = lyr.key, synced = lyr.synced, plain = lyr.plain, source = lyr.source),
                    )
                    lastLyricsJson = j
                    broadcast(j)
                }
            }
            updateClips()
            val st = buildState()
            // usporedba bez pozicije: promjena se šalje odmah, inače jednom u sekundi
            val key = Remote.json.encodeToString(RemoteState.serializer(), st.copy(position = 0.0))
            val now = System.currentTimeMillis()
            if (key != lastKey || now - lastSent >= 1000) {
                lastKey = key
                lastSent = now
                val j = Remote.json.encodeToString(RemoteState.serializer(), st)
                lastStateJson = j
                broadcast(j)
            }
            delay(200)
        }
    }

    /** Kad je spojen tablet i promijeni se pjesma: potraži isječke njezina spota (u pozadini). */
    private fun updateClips() {
        val s = player.state.value
        val track = s.current?.track?.takeIf { s.source == PlaybackManager.Source.YOUTUBE }
        if (track == null || clients.isEmpty() || track.videoId == clipsFor) return
        clipsFor = track.videoId
        clipsJob?.cancel()
        clipsJob = scope.launch {
            val c = runCatching { videoClips.forTrack(track) }.getOrNull()
            // spot nije pronađen: tablet ostaje na zamućenoj naslovnici (ponovno se traži kad pjesma opet zasvira)
            if (clipsFor == track.videoId) {
                clips = c?.let { RemoteClips(track.videoId, it.videoId, it.segments.map { (a, b) -> ClipSegment(a, b) }) }
            }
        }
    }

    private fun buildState(): RemoteState {
        val s = player.state.value
        val cur = s.current
        val song = cur?.track
        val yt = s.source == PlaybackManager.Source.YOUTUBE && cur != null
        val lyr = lyricsSvc.lyrics.value
        return RemoteState(
            box = store.settings.value.boxName,
            source = when {
                s.source == PlaybackManager.Source.RADIO -> "radio"
                yt -> "youtube"
                else -> "none"
            },
            playing = s.isPlaying,
            loading = s.isLoading,
            title = if (yt) song?.title else null,
            artist = if (yt) song?.artistText else null,
            album = if (yt) song?.album?.name else null,
            thumbnail = if (yt) song?.thumbnail?.let(::bigThumb) else null,
            videoId = if (yt) song?.videoId else null,
            position = if (yt) player.livePositionMs() / 1000.0 else 0.0,
            duration = if (yt) s.duration else 0.0,
            station = s.station?.name?.takeIf { s.source == PlaybackManager.Source.RADIO },
            stationLogo = s.station?.favicon?.takeIf { s.source == PlaybackManager.Source.RADIO },
            radioTitle = s.radioTitle?.takeIf { s.source == PlaybackManager.Source.RADIO },
            next = if (s.source == PlaybackManager.Source.RADIO) emptyList()
            else player.queue.value.take(5).map { RemoteTrack(it.track.title, it.track.artistText, it.track.thumbnail) },
            lyricsOpen = yt && lyricsSvc.open.value,
            lyricsKey = if (yt) lyr?.key?.takeIf { it == song?.videoId } else null,
            offsetMs = lyricsSvc.offsetMs(s),
            clips = if (yt) clips?.takeIf { it.key == song?.videoId } else null,
        )
    }

    private fun bigThumb(u: String): String = u.replace(Regex("""=w\d+-h\d+[^/]*$"""), "=w720-h720-l90-rj")

    private fun broadcast(msg: String) {
        for (c in clients) c.send(msg)
    }

    // ------------------------------------------------------------------ TCP

    private fun live(g: Int) = running && generation == g

    private fun acceptLoop(g: Int) {
        while (live(g)) {
            var ss: ServerSocket? = null
            try {
                val created = ServerSocket()
                ss = created
                created.reuseAddress = true
                created.bind(InetSocketAddress(Remote.TCP_PORT))
                server = created
                while (live(g)) {
                    val sock = created.accept()
                    sock.tcpNoDelay = true
                    sock.keepAlive = true
                    val c = Client(sock)
                    clients.add(c)
                    _clientCount.value = clients.size
                    Log.i(TAG, "tablet spojen: ${sock.inetAddress?.hostAddress} (ukupno ${clients.size})")
                    lastLyricsJson?.let(c::send)
                    lastStateJson?.let(c::send)
                    c.start()
                }
            } catch (e: Exception) {
                if (live(g)) {
                    Log.w(TAG, "poslužitelj: $e")
                    runCatching { Thread.sleep(3000) }
                }
            } finally {
                runCatching { ss?.close() }
            }
        }
    }

    private inner class Client(private val socket: Socket) {
        private val queue = LinkedBlockingQueue<String>(100)
        @Volatile private var alive = true

        fun start() {
            thread(name = "jukebox-display-out", isDaemon = true) {
                try {
                    val out = socket.getOutputStream().bufferedWriter(Charsets.UTF_8)
                    while (alive) {
                        val msg = queue.poll(10, TimeUnit.SECONDS) ?: """{"t":"ping"}"""
                        out.write(msg)
                        out.write("\n")
                        out.flush()
                    }
                } catch (_: Exception) {
                } finally {
                    close()
                }
            }
            thread(name = "jukebox-display-in", isDaemon = true) {
                // tablet ne šalje ništa; čitanje služi samo da se primijeti prekid veze
                try {
                    val inp = socket.getInputStream()
                    val buf = ByteArray(256)
                    while (alive && inp.read(buf) >= 0) Unit
                } catch (_: Exception) {
                }
                close()
            }
        }

        fun send(msg: String) {
            if (!alive) return
            if (!queue.offer(msg)) {
                queue.clear()
                queue.offer(msg)
            }
        }

        fun close() {
            if (!alive) return
            alive = false
            runCatching { socket.close() }
            clients.remove(this)
            _clientCount.value = clients.size
            Log.i(TAG, "tablet odspojen (ukupno ${clients.size})")
        }
    }

    // ------------------------------------------------------------------ pronalaženje

    private fun beaconLoop(g: Int) {
        var sock: DatagramSocket? = null
        while (live(g)) {
            try {
                val ds = sock ?: DatagramSocket().apply { broadcast = true }
                sock = ds
                val data = Remote.beacon(Remote.TCP_PORT, store.settings.value.boxName).toByteArray(Charsets.UTF_8)
                for (addr in broadcastAddresses()) {
                    runCatching { ds.send(DatagramPacket(data, data.size, addr, Remote.BEACON_PORT)) }
                }
            } catch (e: Exception) {
                runCatching { sock?.close() }
                sock = null
            }
            runCatching { Thread.sleep(2000) }
        }
        runCatching { sock?.close() }
    }

    private fun broadcastAddresses(): List<InetAddress> {
        val out = mutableListOf<InetAddress>()
        runCatching { out.add(InetAddress.getByName("255.255.255.255")) }
        runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .forEach { ni -> ni.interfaceAddresses.forEach { ia -> ia.broadcast?.let(out::add) } }
        }
        return out.distinct()
    }

    private fun registerNsd() {
        val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        val info = NsdServiceInfo().apply {
            serviceName = store.settings.value.boxName.ifBlank { "Jukebox" }
            serviceType = Remote.NSD_TYPE
            port = Remote.TCP_PORT
        }
        val l = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(si: NsdServiceInfo) { Log.i(TAG, "NSD: objavljen kao ${si.serviceName}") }
            override fun onRegistrationFailed(si: NsdServiceInfo, errorCode: Int) { Log.w(TAG, "NSD: greška $errorCode") }
            override fun onServiceUnregistered(si: NsdServiceInfo) {}
            override fun onUnregistrationFailed(si: NsdServiceInfo, errorCode: Int) {}
        }
        nsdListener = l
        runCatching { mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { Log.w(TAG, "NSD: $it") }
    }

    private fun unregisterNsd() {
        val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdListener?.let { l -> runCatching { mgr.unregisterService(l) } }
        nsdListener = null
    }

    companion object {
        private const val TAG = "JukeboxTablet"
        /** Toliko bez ijednog tableta i tekst otvoren samo za tablet se zatvori. */
        private const val TABLET_GONE_MS = 20_000L

        /** IPv4 adrese boxa na lokalnoj mreži (za ručni upis na tabletu). */
        fun localAddresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress }
                .mapNotNull { it.hostAddress }
        }.getOrDefault(emptyList())
    }
}
