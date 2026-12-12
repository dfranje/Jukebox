package hr.thestala.jukebox.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import hr.thestala.jukebox.core.model.Station
import hr.thestala.jukebox.core.model.Track
import hr.thestala.jukebox.core.radio.RadioBrowser
import hr.thestala.jukebox.core.yt.YtMusic
import hr.thestala.jukebox.data.SavedQueue
import hr.thestala.jukebox.data.SavedQueueEntry
import hr.thestala.jukebox.data.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Srce jukeboxa: red čekanja, YouTube reprodukcija (2 playera + stapanje),
 * radio, automatski nastavak i nadzor zaglavljivanja.
 *
 * Logika je prenesena iz stare web verzije (index.php):
 *  - stapanje (crossfade) pjesama, trajanje iz postavki (zadano 10 s)
 *  - ručno dodane pjesme idu ispred automatskih
 *  - kad se red isprazni, puni se "radio" nastavkom (YouTube Music)
 *  - nadzor svake 2 s: pjesma nije krenula / stoji / prošla kraj
 *  - ako se verzija ne može pustiti (zabrana ugradnje), traži se druga
 *  - ručno dodana pjesma prekida radio kratkim utišavanjem
 *
 * Sve metode se pozivaju na glavnoj niti.
 */
class PlaybackManager(
    context: Context,
    private val scope: CoroutineScope,
    private val yt: YtMusic,
    private val radioApi: RadioBrowser,
    private val store: Store,
) : YtWebPlayer.Listener, RadioPlayer.Listener {

    data class QueueEntry(val id: Long, val track: Track, val auto: Boolean = false)

    enum class Source { NONE, YOUTUBE, RADIO }
    enum class Repeat { OFF, ALL, ONE }
    private enum class Transition { CUT, SHORT, CROSSFADE }

    data class State(
        val source: Source = Source.NONE,
        val current: QueueEntry? = null,
        val station: Station? = null,
        val radioTitle: String? = null,
        val isPlaying: Boolean = false,
        val isLoading: Boolean = false,
        val position: Double = 0.0,
        val duration: Double = 0.0,
        val shuffle: Boolean = false,
        val repeat: Repeat = Repeat.OFF,
        val crossfading: Boolean = false,
        /** SystemClock.elapsedRealtime() kad je [position] izmjerena (za tekst pjesme u ritmu) */
        val posAt: Long = 0L,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    /** Pjesme koje dolaze (bez trenutne). */
    private val _queue = MutableStateFlow<List<QueueEntry>>(emptyList())
    val queue: StateFlow<List<QueueEntry>> = _queue

    /**
     * Kraj večeri: glazba se u zadano vrijeme ([at], elapsedRealtime) ili kad
     * završi pjesma koja svira ([afterTrack]) polako stiša i stane.
     * [minutes]: odabrani izbor (za prikaz u postavkama).
     */
    data class Sleep(val at: Long = 0L, val afterTrack: Boolean = false, val minutes: Int = 0) {
        val active: Boolean get() = at > 0L || afterTrack
    }
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private var netWaitJob: Job? = null

    private val _sleep = MutableStateFlow(Sleep())
    val sleep: StateFlow<Sleep> = _sleep
    private var sleepJob: Job? = null

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages

    /** Adresa aplikacije kao "origin" playera (kao android-youtube-player v13). */
    private val appOrigin = "https://" + context.packageName

    /** Moguće adrese playera; ako YouTube odbija jednu (152/153), automatski se prelazi na sljedeću. */
    val originChoices: List<String> = listOf(appOrigin, "https://www.youtube-nocookie.com", "https://localhost")

    fun effectiveOrigin(stored: String = store.settings.value.playerOrigin): String =
        stored.takeIf { it.isNotBlank() && !it.contains("://www.youtube.com") } ?: appOrigin

    val web = YtWebPlayer(context, effectiveOrigin(), this)
    val radio = RadioPlayer(context, this)

    private var nextId = 1L
    private fun newId() = nextId++

    private var activeSlot = 0
    private val slotVideo = arrayOfNulls<String>(2)
    private val pendingLoad = arrayOfNulls<Pair<String, Int>>(2)
    /** Stapanje koje čeka da nova pjesma krene; [oldEndsAt]: kad stara pjesma sama završi (elapsedRealtime). */
    private data class PendingFade(val from: Int, val to: Int, val ms: Long, val oldEndsAt: Long)
    private var pendingFade: PendingFade? = null
    private var crossfadeOldEndsAt = Long.MAX_VALUE
    private var fadeJob: Job? = null
    private var pendingFadeTimeout: Job? = null
    private var playJob: Job? = null
    private var autoFillJob: Job? = null
    private var radioFadeJob: Job? = null

    private val history = ArrayDeque<Track>()
    private var radioContext: List<Station> = emptyList()

    // nadzor
    private var userPaused = false
    private var crossfadeTriggered = false
    private var trackStartMs = 0L
    private var lastPos = -1.0
    private var lastProgressMs = 0L
    private var lastYtState = YtWebPlayer.UNSTARTED
    private var lastPausedSinceMs = 0L
    private var nudged = false
    private var startedOk = false
    private var countedPlay = false
    private var failuresInRow = 0
    private var recoveryUntil = 0L
    private var altEntryId = -1L
    private var altAttempts = 0
    private val triedIds = mutableSetOf<String>()

    /** Aktivnost je u prvom planu (kad nije, JS timeri u WebViewu se usporavaju pa nadzor miruje). */
    var foreground = true
        set(v) {
            field = v
            if (v) {
                // nakon povratka u prvi plan kreni nadzor ispočetka (timeri su bili usporeni)
                lastProgressMs = now()
                trackStartMs = now()
            }
        }

    private val crossfadeSec get() = store.settings.value.crossfadeSec
    private val autoContinue get() = store.settings.value.autoContinue

    init {
        yt.songVersionCache.putAll(store.songVersions.value)
        restoreQueue()
        scope.launch {
            while (isActive) {
                delay(2000)
                runCatching { watchdog() }
            }
        }
    }

    private fun now() = SystemClock.elapsedRealtime()
    private fun say(msg: String) {
        Log.i(TAG, "poruka: $msg")
        _messages.tryEmit(msg)
    }

    /** Kratka poruka na ekranu (npr. stanje Bluetooth pojačala). */
    fun announce(msg: String) = say(msg)

    // =====================================================================
    // RED ČEKANJA
    // =====================================================================

    private fun restoreQueue() {
        // pjesma koja je svirala kad je aplikacija ugašena vraća se na početak reda
        val saved = store.savedQueue.value
        val restored = listOfNotNull(saved.current?.let { QueueEntry(newId(), it) }) +
            saved.entries.map { QueueEntry(newId(), it.track, it.auto) }
        _queue.value = restored
    }

    private fun saveQueue() {
        store.saveQueue(
            SavedQueue(
                current = _state.value.current?.track,
                entries = _queue.value.map { SavedQueueEntry(it.track, it.auto) },
            ),
        )
    }

    private fun setQueue(list: List<QueueEntry>) {
        _queue.value = list
        saveQueue()
    }

    /** Ubaci ručne stavke iza zadnje ručne (ispred automatskih). */
    private fun insertManual(entries: List<QueueEntry>, atFront: Boolean = false) {
        val q = _queue.value
        val idx = if (atFront) 0 else q.indexOfFirst { it.auto }.let { if (it < 0) q.size else it }
        setQueue(q.subList(0, idx) + entries + q.subList(idx, q.size))
    }

    /** Dodaj pjesmu u red. Ako ništa ne svira (ili svira radio), kreće odmah. */
    fun enqueue(track: Track): String {
        val entry = QueueEntry(newId(), track)
        val s = _state.value
        return when {
            s.source == Source.RADIO && s.isPlaying -> {
                insertManual(listOf(entry), atFront = true)
                advanceTo(takeById(entry.id), Transition.SHORT, finished = false)
                "Radio se gasi — svira tvoja pjesma"
            }
            s.current == null || s.source != Source.YOUTUBE -> {
                // pjesma koju je radio prekinuo svira odmah nakon ove
                val paused = s.current?.let { listOf(it.copy(id = newId())) }.orEmpty()
                insertManual(listOf(entry) + paused, atFront = true)
                advanceTo(takeById(entry.id), Transition.CUT, finished = false)
                "Svira sada"
            }
            else -> {
                insertManual(listOf(entry))
                "Dodano u red"
            }
        }
    }

    /** Ubaci pjesmu odmah iza trenutne. Ako ne svira YouTube pjesma, kreće odmah (kao [enqueue]). */
    fun playNext(track: Track): String {
        val s = _state.value
        if (s.current == null || s.source != Source.YOUTUBE) return enqueue(track)
        insertManual(listOf(QueueEntry(newId(), track)), atFront = true)
        return "Svira sljedeća"
    }

    /** Pusti odmah (trenutna pjesma ide u povijest, red ostaje). */
    fun playNow(track: Track) {
        val entry = QueueEntry(newId(), track)
        insertManual(listOf(entry), atFront = true)
        val t = if (_state.value.source == Source.RADIO && _state.value.isPlaying) Transition.SHORT else Transition.CUT
        advanceTo(takeById(entry.id), t, finished = _state.value.current != null)
    }

    /** "Pusti sve": popis ide na početak reda, prva pjesma kreće odmah. */
    fun playAll(tracks: List<Track>, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val list = (if (shuffle) tracks.shuffled() else tracks).distinctBy { it.videoId }
        val entries = list.map { QueueEntry(newId(), it) }
        // automatske stavke više nemaju smisla kad netko pusti cijeli popis
        setQueue(_queue.value.filterNot { it.auto })
        insertManual(entries, atFront = true)
        val t = if (_state.value.source == Source.RADIO && _state.value.isPlaying) Transition.SHORT else Transition.CUT
        advanceTo(takeById(entries.first().id), t, finished = _state.value.current != null)
    }

    fun enqueueAll(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val entries = tracks.distinctBy { it.videoId }.map { QueueEntry(newId(), it) }
        insertManual(entries)
        if (_state.value.current == null) advance(Transition.CUT, finished = false)
    }

    fun remove(id: Long) = setQueue(_queue.value.filterNot { it.id == id })

    fun clearQueue() = setQueue(emptyList())

    fun shuffleQueue() {
        val q = _queue.value
        val manual = q.filterNot { it.auto }.shuffled()
        val auto = q.filter { it.auto }.shuffled()
        setQueue(manual + auto)
    }

    /** Dodir na stavku u redu — svira odmah. */
    fun jumpTo(id: Long) {
        val e = takeById(id) ?: return
        advanceTo(e, Transition.CUT, finished = _state.value.current != null)
    }

    private fun takeById(id: Long): QueueEntry? {
        val q = _queue.value
        val e = q.firstOrNull { it.id == id } ?: return null
        setQueue(q.filterNot { it.id == id })
        return e
    }

    private fun takeNext(): QueueEntry? {
        val q = _queue.value
        if (q.isEmpty()) return null
        val e = if (_state.value.shuffle) {
            val manual = q.filterNot { it.auto }
            (if (manual.isNotEmpty()) manual.random() else q.first())
        } else q.first()
        setQueue(q.filterNot { it.id == e.id })
        return e
    }

    fun toggleShuffle() = _state.update { it.copy(shuffle = !it.shuffle) }

    fun cycleRepeat() = _state.update {
        it.copy(repeat = when (it.repeat) { Repeat.OFF -> Repeat.ALL; Repeat.ALL -> Repeat.ONE; Repeat.ONE -> Repeat.OFF })
    }

    // =====================================================================
    // KONTROLE
    // =====================================================================

    fun togglePlay(): Boolean {
        val s = _state.value
        when (s.source) {
            Source.RADIO -> {
                if (s.isPlaying) stopRadio() else s.station?.let { resumeRadio() }
                return true
            }
            else -> {
                val cur = s.current
                if (cur == null) {
                    if (_queue.value.isNotEmpty()) { advance(Transition.CUT, finished = false); return true }
                    return false
                }
                if (s.isPlaying) {
                    userPaused = true
                    finishFadeNow()
                    web.pause(activeSlot)
                    _state.update { it.copy(isPlaying = false) }
                } else {
                    userPaused = false
                    if (slotVideo[activeSlot] != cur.track.videoId || s.source != Source.YOUTUBE) {
                        beginOnSlot(cur, Transition.CUT)
                    } else {
                        web.play(activeSlot)
                        _state.update { it.copy(isPlaying = true) }
                    }
                }
                return true
            }
        }
    }

    fun next() {
        if (_state.value.source == Source.RADIO) { radioNext(); return }
        failuresInRow = 0
        crossfadeTriggered = true
        advance(Transition.CUT, finished = true, manual = true)
    }

    fun previous() {
        val s = _state.value
        if (s.source == Source.RADIO) return
        if (s.position > 5 || history.isEmpty()) {
            seekTo(0.0)
            return
        }
        val prev = history.removeFirst()
        s.current?.let { insertManual(listOf(it.copy(id = newId())), atFront = true) }
        beginResolved(QueueEntry(newId(), prev), Transition.CUT)
    }

    fun seekFraction(f: Float) {
        val d = _state.value.duration
        if (d > 0) seekTo(d * f.coerceIn(0f, 1f))
    }

    fun seekTo(sec: Double) {
        if (_state.value.source != Source.YOUTUBE) return
        web.seek(activeSlot, sec)
        lastProgressMs = now()
        lastPos = sec
        crossfadeTriggered = false
        _state.update { it.copy(position = sec, posAt = SystemClock.elapsedRealtime()) }
    }

    // =====================================================================
    // YOUTUBE REPRODUKCIJA
    // =====================================================================

    private fun advance(t: Transition, finished: Boolean, manual: Boolean = false) {
        val cur = _state.value.current
        if (cur != null && finished && !manual && _sleep.value.afterTrack) {
            endAfterTrack(cur, t)
            return
        }
        if (cur != null && finished) {
            pushHistory(cur.track)
            val rep = _state.value.repeat
            if (rep == Repeat.ONE && !manual) {
                beginOnSlot(cur, Transition.CUT)
                return
            }
            if (rep == Repeat.ALL) insertManual(listOf(cur.copy(id = newId(), auto = false)))
        }
        val next = takeNext()
        if (next != null) {
            beginResolved(next, t)
            return
        }
        if (!autoContinue) {
            stopYoutube()
            return
        }
        val seed = cur?.track ?: history.firstOrNull()
        if (seed == null) { stopYoutube(); return }
        _state.update { it.copy(isLoading = true) }
        playJob?.cancel()
        val fromRadio = cur != null && cur.auto
        playJob = scope.launch {
            // ako se nastavak već dohvaća u pozadini, pričekaj ga umjesto da se dohvaća dvaput
            autoFillJob?.takeIf { it.isActive }?.join()
            val ok = _queue.value.isNotEmpty() || fillAuto(seed, fromRadio)
            val n = if (ok) takeNext() else null
            if (n != null) beginResolved(n, t) else {
                say("Red je prazan")
                stopYoutube()
            }
        }
    }

    private fun advanceTo(e: QueueEntry?, t: Transition, finished: Boolean) {
        if (e == null) return
        val cur = _state.value.current
        if (cur != null && finished) pushHistory(cur.track)
        beginResolved(e, t)
    }

    private fun pushHistory(t: Track) {
        if (history.firstOrNull()?.videoId != t.videoId) history.addFirst(t)
        while (history.size > 100) history.removeLast()
    }

    private fun stopYoutube() {
        finishFadeNow()
        web.stop(0); web.stop(1)
        slotVideo[0] = null; slotVideo[1] = null
        _state.update { it.copy(current = null, isPlaying = false, isLoading = false, position = 0.0, duration = 0.0, source = if (it.source == Source.YOUTUBE) Source.NONE else it.source) }
        saveQueue()
    }

    /** Pronađi "Pjesma" verziju (ako ima), pa pusti. */
    private fun beginResolved(entry: QueueEntry, t: Transition) {
        playJob?.cancel()
        _state.update { it.copy(isLoading = true, current = entry, position = 0.0, duration = (entry.track.durationSec ?: 0).toDouble()) }
        playJob = scope.launch {
            val resolved = withTimeoutOrNull(7000) { resolve(entry.track) } ?: entry.track
            Log.i(TAG, "pusti \"${entry.track.title}\" ${entry.track.kind} ${entry.track.videoId} -> ${resolved.kind} ${resolved.videoId}")
            beginOnSlot(entry.copy(track = resolved), t)
        }
    }

    /** Trenutna pozicija u ms (između dva javljanja playera dodaje proteklo vrijeme). */
    fun livePositionMs(): Long {
        val s = _state.value
        var p = s.position * 1000
        if (s.isPlaying && !s.isLoading && s.source == Source.YOUTUBE && s.posAt > 0) {
            p += (SystemClock.elapsedRealtime() - s.posAt).coerceIn(0L, 2000L)
        }
        if (s.duration > 0) p = p.coerceAtMost(s.duration * 1000)
        return p.toLong()
    }

    private suspend fun resolve(track: Track): Track {
        if (track.isSong) return track
        val r = yt.preferSong(track)
        store.rememberSongVersion(track.videoId, r)
        return r
    }

    private fun beginOnSlot(e: QueueEntry, t: Transition) {
        val vid = e.track.videoId
        val s = _state.value

        // radio van
        if (s.source == Source.RADIO || radio.isPlaying) {
            fadeRadioOut(if (t == Transition.CUT) 300 else PREKID_FADE_MS)
        }

        val wasPlayingYt = s.source == Source.YOUTUBE && s.isPlaying && slotVideo[activeSlot] != null
        finishFadeNow()

        val fadeMs = when (t) {
            Transition.CROSSFADE -> crossfadeSec * 1000L
            Transition.SHORT -> 2500L
            Transition.CUT -> 0L
        }

        if (wasPlayingYt && fadeMs > 0 && web.isReady(0) && web.isReady(1)) {
            val from = activeSlot
            val to = 1 - from
            slotVideo[to] = vid
            loadSlot(to, vid, 0)
            activeSlot = to
            pendingFade = PendingFade(from, to, fadeMs, if (t == Transition.CROSSFADE) crossfadeOldEndsAt else Long.MAX_VALUE)
            pendingFadeTimeout?.cancel()
            pendingFadeTimeout = scope.launch {
                delay(8000)
                // nova pjesma nije krenula — ne puštaj staru da svira dalje u nedogled
                pendingFade?.let { pf -> web.stop(pf.from); slotVideo[pf.from] = null; pendingFade = null }
                web.volume(activeSlot, 100)
            }
        } else {
            val other = 1 - activeSlot
            web.stop(other)
            slotVideo[other] = null
            slotVideo[activeSlot] = vid
            loadSlot(activeSlot, vid, 100)
        }

        if (e.id != altEntryId) {
            altEntryId = e.id
            altAttempts = 0
            triedIds.clear()
        }
        triedIds.add(vid)

        userPaused = false
        crossfadeTriggered = false
        trackStartMs = now()
        lastPos = -1.0
        lastProgressMs = now()
        nudged = false
        startedOk = false
        countedPlay = false
        lastYtState = YtWebPlayer.UNSTARTED

        _state.update {
            it.copy(
                source = Source.YOUTUBE,
                current = e,
                isPlaying = true,
                isLoading = true,
                position = 0.0,
                posAt = SystemClock.elapsedRealtime(),
                duration = (e.track.durationSec ?: 0).toDouble(),
            )
        }
        saveQueue()
        maybeAutoFill()
    }

    private fun loadSlot(slot: Int, vid: String, volume: Int) {
        if (web.isReady(slot)) {
            pendingLoad[slot] = null
            web.load(slot, vid, 0.0, volume)
        } else {
            pendingLoad[slot] = vid to volume
            if (web.apiFailed) web.reload()
        }
    }

    private fun runFade(from: Int, to: Int, ms: Long) {
        fadeJob?.cancel()
        pendingFadeTimeout?.cancel()
        _state.update { it.copy(crossfading = true) }
        fadeJob = scope.launch {
            val steps = max(1, (ms / 100).toInt())
            for (i in 1..steps) {
                val x = i.toDouble() / steps
                // jednaka snaga: zbroj snaga ostaje stalan, nema "rupe" u sredini
                web.volume(from, (cos(x * PI / 2) * 100).roundToInt())
                web.volume(to, (sin(x * PI / 2) * 100).roundToInt())
                delay(ms / steps)
            }
            web.stop(from)
            slotVideo[from] = null
            web.volume(to, 100)
            _state.update { it.copy(crossfading = false) }
        }
    }

    /** Prekini stapanje odmah: stara pjesma stane, nova ide punom glasnoćom. */
    private fun finishFadeNow() {
        pendingFadeTimeout?.cancel()
        val pf = pendingFade
        if (pf != null) {
            web.stop(pf.from); slotVideo[pf.from] = null
            pendingFade = null
        }
        if (fadeJob?.isActive == true) {
            fadeJob?.cancel()
            val other = 1 - activeSlot
            web.stop(other); slotVideo[other] = null
            web.volume(activeSlot, 100)
        }
        _state.update { it.copy(crossfading = false) }
    }

    // ---------------------------------------------------------------- automatski nastavak

    private fun maybeAutoFill() {
        if (!autoContinue) return
        if (_queue.value.isNotEmpty()) return
        if (autoFillJob?.isActive == true) return
        val cur = _state.value.current ?: return
        autoFillJob = scope.launch { fillAuto(cur.track, fromRadio = cur.auto) }
    }

    /**
     * Radio za automatski nastavak. Pamti početnu pjesmu i token sljedeće stranice,
     * pa se nastavlja isti radio (kao na YouTube Musicu) umjesto da se svaki put
     * ponovno pokreće od zadnje pjesme i polako odluta.
     */
    private class AutoRadio(val seed: Track) {
        var token: String? = null
        var started = false
        val buffer = ArrayDeque<Track>()
        /** Stranice se preklapaju (svaka ponovi dio prethodne), pa pamti što je već bilo. */
        val seen = HashSet<String>().apply { add(seed.videoId) }
    }
    private var autoRadio: AutoRadio? = null

    /**
     * Dopuni red sličnim pjesmama. [fromRadio]: pjesma koja svira je došla iz
     * automatskog nastavka, pa se nastavlja isti radio; inače (ručno odabrana
     * pjesma) kreće novi radio od nje.
     */
    private suspend fun fillAuto(seed: Track, fromRadio: Boolean): Boolean {
        val exclude = HashSet<String>()
        history.take(60).forEach { exclude.add(it.videoId) }
        _queue.value.forEach { exclude.add(it.track.videoId) }
        _state.value.current?.let { exclude.add(it.track.videoId) }
        var radio = autoRadio?.takeIf { fromRadio } ?: AutoRadio(seed).also { autoRadio = it }
        var tracks = withTimeoutOrNull(20_000) { takeFromRadio(radio, exclude, AUTO_BATCH) }.orEmpty()
        if (tracks.isEmpty() && radio.seed.videoId != seed.videoId) {
            // radio je presušio: novi radio od pjesme koja svira
            radio = AutoRadio(seed).also { autoRadio = it }
            tracks = withTimeoutOrNull(12_000) { takeFromRadio(radio, exclude, AUTO_BATCH) }.orEmpty()
        }
        if (tracks.isEmpty()) {
            // zadnja linija obrane: nešto iz domaće povijesti
            tracks = store.history.value.values
                .filter { it.track.videoId !in exclude }
                .shuffled().take(8).map { it.track }
        }
        if (tracks.isEmpty()) return false
        setQueue(_queue.value + tracks.map { QueueEntry(newId(), it, auto = true) })
        return true
    }

    /** Uzmi do [limit] pjesama iz radija; po potrebi dohvati sljedeće stranice (najviše 3 odjednom). */
    private suspend fun takeFromRadio(r: AutoRadio, exclude: MutableSet<String>, limit: Int): List<Track> {
        val out = mutableListOf<Track>()
        var pages = 0
        while (out.size < limit) {
            if (r.buffer.isEmpty()) {
                if (r.started && r.token == null) break // radio nema više stranica
                if (pages >= 3) break
                val page = runCatching { yt.radioPage(r.seed, r.token) }
                    .onFailure { Log.w(TAG, "radio: ${it.message}") }
                    .getOrNull() ?: break
                pages++
                r.started = true
                r.token = page.continuation
                page.tracks.forEach { if (r.seen.add(it.videoId)) r.buffer.addLast(it) }
                if (r.buffer.isEmpty()) continue
            }
            val t = r.buffer.removeFirst()
            if (t.videoId in exclude) continue
            exclude.add(t.videoId)
            out.add(t)
        }
        return out
    }

    // ---------------------------------------------------------------- greške i nadzor

    private fun handleFailure(reason: String) {
        Log.w(TAG, "neuspjeh: $reason (${_state.value.current?.track?.title})")
        val cur = _state.value.current ?: return
        if (playJob?.isActive == true) return
        if (!online()) {
            // bez interneta svaka bi pjesma "pukla" — ne preskači cijeli red, pričekaj vezu
            waitForNetwork()
            return
        }
        if (altAttempts < MAX_ALTERNATIVES) {
            altAttempts++
            playJob = scope.launch {
                val alt = withTimeoutOrNull(9000) { yt.alternatives(cur.track, triedIds) }.orEmpty().firstOrNull()
                if (alt != null) {
                    say("Ova verzija se ne može pustiti — puštam drugu")
                    beginOnSlot(cur.copy(track = alt), Transition.CUT)
                } else skipBroken()
            }
        } else skipBroken()
    }

    /**
     * Ima li box internet. Bez mreže sigurno nema. Android uz to provjerava ima li
     * mreža stvarno izlaz na internet ("validated"), ali na nekim boxovima ta
     * provjera nikad ne uspije — zato se na nju oslanja tek kad je na ovom boxu
     * barem jednom uspjela ([validationWorks]).
     */
    private fun online(): Boolean = runCatching {
        val caps = connectivity?.getNetworkCapabilities(connectivity.activeNetwork) ?: return@runCatching false
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return@runCatching false
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        if (validated) validationWorks = true
        validated || !validationWorks
    }.getOrDefault(true)
    private var validationWorks = false

    /** Pričekaj internet pa ponovno pokreni pjesmu koja je tada na redu (možda je u međuvremenu odabrana druga). */
    private fun waitForNetwork() {
        if (netWaitJob?.isActive == true) return
        say("Nema interneta — čekam vezu")
        _state.update { it.copy(isLoading = true) }
        netWaitJob = scope.launch {
            while (!online()) delay(3000)
            delay(1500)
            val s = _state.value
            val c = s.current
            if (s.source == Source.YOUTUBE && c != null && !userPaused) {
                say("Internet je opet tu")
                beginOnSlot(c, Transition.CUT)
            }
        }
    }

    private fun skipBroken() {
        failuresInRow++
        if (failuresInRow >= 3) {
            failuresInRow = 0
            recoveryUntil = now() + 60_000
            say("Problem s reprodukcijom — novi pokušaj za minutu")
            return
        }
        say("Pjesma se ne može pustiti — preskačem")
        advance(Transition.CUT, finished = false, manual = true)
    }

    private fun watchdog() {
        val s = _state.value
        if (s.source != Source.YOUTUBE || s.current == null || userPaused || !foreground) return
        if (playJob?.isActive == true || netWaitJob?.isActive == true) return
        val t = now()
        if (t < recoveryUntil) return
        if (recoveryUntil != 0L) {
            recoveryUntil = 0L
            beginOnSlot(s.current, Transition.CUT)
            return
        }
        val sinceStart = t - trackStartMs
        val sinceProgress = t - lastProgressMs

        // YouTube je sam pauzirao (npr. "nastavi gledati?") — nastavi
        if (lastYtState == YtWebPlayer.PAUSED && t - lastPausedSinceMs > 5000) {
            web.play(activeSlot)
            lastPausedSinceMs = t
        }

        if (!startedOk) {
            // dok ide reklama stanje je "svira" ali pozicija stoji — zato duži rok
            val limit = if (lastYtState == YtWebPlayer.PLAYING) 90_000 else START_TIMEOUT_MS
            if (sinceStart > 8000 && !nudged && lastYtState != YtWebPlayer.PLAYING) {
                nudged = true
                web.play(activeSlot)
            }
            if (sinceStart > limit) handleFailure("nije krenulo")
            return
        }
        if (sinceProgress > STALL_NUDGE_MS && !nudged) {
            nudged = true
            web.play(activeSlot)
        }
        val stallLimit = if (lastYtState == YtWebPlayer.PLAYING) 60_000 else STALL_TIMEOUT_MS
        if (sinceProgress > stallLimit) {
            handleFailure("zaglavilo")
            return
        }
        // prošla je kraj, a ENDED nije stigao
        if (s.duration > 0 && lastPos >= s.duration - 0.6 && sinceProgress > 3000) {
            advance(Transition.CUT, finished = true)
        }
    }

    // ---------------------------------------------------------------- događaji playera

    override fun onPlayerReady(slot: Int) {
        if (slot !in 0..1) return
        pendingLoad[slot]?.let { (vid, vol) ->
            pendingLoad[slot] = null
            if (slotVideo[slot] == vid) web.load(slot, vid, 0.0, vol)
        }
    }

    override fun onPlayerState(slot: Int, state: Int, videoId: String?) {
        if (slot != activeSlot) return
        if (videoId != null && slotVideo[slot] != null && videoId != slotVideo[slot]) return
        lastYtState = state
        when (state) {
            YtWebPlayer.PLAYING -> {
                pendingFade?.let { pf ->
                    pendingFade = null
                    // stapanje traje koliko je zadano, ali ne dulje nego što staroj pjesmi još ostaje
                    val left = pf.oldEndsAt - SystemClock.elapsedRealtime()
                    runFade(pf.from, pf.to, min(pf.ms, left).coerceAtLeast(1000L))
                }
                _state.update { it.copy(isPlaying = true, isLoading = false) }
            }
            YtWebPlayer.PAUSED -> {
                lastPausedSinceMs = now()
                if (userPaused) _state.update { it.copy(isPlaying = false, isLoading = false) }
            }
            YtWebPlayer.BUFFERING -> _state.update { it.copy(isLoading = true) }
            YtWebPlayer.ENDED -> {
                if (!crossfadeTriggered && _state.value.source == Source.YOUTUBE) {
                    crossfadeTriggered = true
                    advance(Transition.CUT, finished = true)
                }
            }
        }
    }

    override fun onPlayerError(slot: Int, code: Int, videoId: String?) {
        if (code == -2) return // player još nije spreman — učitat će se iz pendingLoad
        if (slot != activeSlot) {
            // stara pjesma u stapanju javlja grešku — samo je ugasi
            web.stop(slot); slotVideo[slot] = null
            return
        }
        if (videoId != null && slotVideo[slot] != null && videoId != slotVideo[slot]) return
        if ((code == 152 || code == 153) && videoId != null) {
            identityErrors++
            if (identityErrors >= 2 && autoOriginSwitches < originChoices.size - 1) {
                switchOriginAndRetry()
                return
            }
        }
        handleFailure("greška $code")
    }

    override fun onPlayerTick(slot: Int, position: Double, duration: Double, state: Int, videoId: String?) {
        if (slot != activeSlot || _state.value.source != Source.YOUTUBE) return
        if (videoId != null && slotVideo[slot] != null && videoId != slotVideo[slot]) return
        val t = now()
        lastYtState = state
        if (position > lastPos + 0.2) {
            lastProgressMs = t
            if (position > 1.0 && !startedOk) {
                startedOk = true
                nudged = false
                if (!validationWorks) online() // zapamti radi li provjera mreže na ovom boxu
            }
            if (position > 8.0) {
                failuresInRow = 0
                identityErrors = 0
            }
        }
        lastPos = position
        val cur = _state.value.current
        if (!countedPlay && cur != null && (position > 30 || (duration > 0 && position > duration / 2))) {
            countedPlay = true
            store.recordPlay(cur.track)
        }
        val d = if (duration > 1) duration else _state.value.duration
        _state.update {
            it.copy(
                position = position,
                posAt = SystemClock.elapsedRealtime(),
                duration = d,
                isLoading = state == YtWebPlayer.BUFFERING || (state != YtWebPlayer.PLAYING && !startedOk),
                isPlaying = if (userPaused) false else it.isPlaying,
            )
        }
        // Stapanje kreće malo prije (CROSSFADE_LEAD_SEC) da se nova pjesma stigne
        // učitati, pa se pjesme stvarno preklope koliko je zadano.
        val cf = crossfadeSec
        if (cf > 0 && !crossfadeTriggered && !userPaused && state == YtWebPlayer.PLAYING &&
            d >= max(20, cf * 3) && d - position <= cf + CROSSFADE_LEAD_SEC && crossfadeFits(cur)
        ) {
            crossfadeTriggered = true
            crossfadeOldEndsAt = SystemClock.elapsedRealtime() + ((d - position) * 1000).toLong()
            advance(Transition.CROSSFADE, finished = true)
        }
    }

    /**
     * Ne stapaj pjesme s istog albuma (albumi često idu bez pauze, jedna pjesma
     * prelazi u drugu) ni kad je uključeno ponavljanje jedne pjesme.
     */
    private fun crossfadeFits(cur: QueueEntry?): Boolean {
        if (_state.value.repeat == Repeat.ONE) return false
        val next = _queue.value.firstOrNull() ?: return true
        val a = cur?.track?.album?.browseId ?: return true
        return a != next.track.album?.browseId
    }

    // ---------------------------------------------------------------- kraj večeri

    /** Glazba se polako stiša i stane za [minutes] minuta. */
    fun sleepIn(minutes: Int) {
        sleepJob?.cancel()
        val at = SystemClock.elapsedRealtime() + minutes * 60_000L
        _sleep.value = Sleep(at = at, minutes = minutes)
        sleepJob = scope.launch {
            delay((at - SystemClock.elapsedRealtime() - SLEEP_FADE_MS).coerceAtLeast(0L))
            fadeOutAndStop(SLEEP_FADE_MS)
            _sleep.value = Sleep()
            say("Kraj večeri — glazba je zaustavljena")
        }
    }

    /** Glazba stane kad završi pjesma koja svira (radio se stiša i stane odmah). */
    fun sleepAfterTrack() {
        sleepJob?.cancel()
        if (_state.value.source == Source.RADIO) {
            sleepIn(0)
            return
        }
        _sleep.value = Sleep(afterTrack = true, minutes = -1)
    }

    fun cancelSleep() {
        sleepJob?.cancel()
        _sleep.value = Sleep()
    }

    /** Pjesma je (gotovo) završila, a uključeno je "nakon ove pjesme": stiša se do kraja i stane. */
    private fun endAfterTrack(cur: QueueEntry, t: Transition) {
        crossfadeTriggered = true
        val left = if (t == Transition.CROSSFADE) crossfadeOldEndsAt - SystemClock.elapsedRealtime() else 0L
        sleepJob?.cancel()
        sleepJob = scope.launch {
            if (left > 1500) fadeOutAndStop(left - 500)
            _sleep.value = Sleep()
            // pjesma je gotova: sljedeći "Pusti" kreće od sljedeće pjesme u redu
            pushHistory(cur.track)
            stopYoutube()
            say("Kraj večeri — glazba je zaustavljena")
        }
    }

    /**
     * Polako stišaj (krivulja cos, bez naglog pada na kraju) pa zaustavi ono što svira.
     * Ako se prekine (npr. timer otkazan), glasnoća se vraća.
     */
    private suspend fun fadeOutAndStop(ms: Long) {
        val s = _state.value
        if (!s.isPlaying) return
        val steps = max(1, (ms / 100).toInt())
        if (s.source == Source.RADIO) {
            radioFadeJob?.cancel()
            val start = radio.volume
            try {
                for (i in 1..steps) {
                    radio.setVolume((start * cos(i.toDouble() / steps * PI / 2)).toFloat())
                    delay(ms / steps)
                }
                delay(800)
            } catch (e: CancellationException) {
                radio.setVolume(start)
                throw e
            }
            stopRadio()
            return
        }
        finishFadeNow()
        crossfadeTriggered = true // bez stapanja dok se stišava
        try {
            for (i in 1..steps) {
                web.volume(activeSlot, (cos(i.toDouble() / steps * PI / 2) * 100).roundToInt())
                delay(ms / steps)
            }
            delay(800)
        } catch (e: CancellationException) {
            web.volume(activeSlot, 100)
            throw e
        }
        userPaused = true
        web.pause(activeSlot)
        web.volume(activeSlot, 100)
        _state.update { it.copy(isPlaying = false) }
    }

    override fun onApiError() {
        say("YouTube player se ne može učitati — provjeri internet")
        scope.launch {
            delay(15_000)
            web.reload()
        }
    }

    // =====================================================================
    // RADIO
    // =====================================================================

    fun playStation(st: Station, context: List<Station> = emptyList()) {
        if (context.isNotEmpty()) radioContext = context
        // YouTube utihni i pauziraj (pjesma ostaje u playeru, može se nastaviti)
        val s = _state.value
        if (s.source == Source.YOUTUBE && s.isPlaying) fadeYoutubeOut()
        radioFadeJob?.cancel()
        radio.play(st, 1f)
        _state.update { it.copy(source = Source.RADIO, station = st, radioTitle = null, isPlaying = true, isLoading = true) }
        store.addRecentStation(st)
        scope.launch { radioApi.click(st.uuid) }
    }

    private fun resumeRadio() {
        val st = _state.value.station ?: return
        playStation(st)
    }

    fun stopRadio() {
        radioFadeJob?.cancel()
        radio.stop()
        _state.update { it.copy(isPlaying = false, isLoading = false) }
    }

    fun radioNext() {
        val cur = _state.value.station
        val list = radioContext.ifEmpty { store.radio.value.favorites }.ifEmpty { store.radio.value.recent }
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.uuid == cur?.uuid }
        playStation(list[(idx + 1).mod(list.size)])
    }

    private fun fadeYoutubeOut() {
        userPaused = true
        finishFadeNow()
        val slot = activeSlot
        scope.launch {
            for (i in 10 downTo 0) {
                web.volume(slot, i * 10)
                delay(150)
            }
            web.pause(slot)
            web.volume(slot, 100)
        }
        _state.update { it.copy(isPlaying = false) }
    }

    private fun fadeRadioOut(ms: Int) {
        radioFadeJob?.cancel()
        if (!radio.isPlaying) { radio.stop(); return }
        radioFadeJob = scope.launch {
            val steps = max(1, ms / 100)
            val start = radio.volume
            for (i in steps downTo 0) {
                radio.setVolume(start * i / steps)
                delay(100)
            }
            radio.stop()
            radio.setVolume(1f)
        }
    }

    override fun onRadioPlaying(playing: Boolean) {
        if (_state.value.source != Source.RADIO) return
        if (playing) _state.update { it.copy(isPlaying = true, isLoading = false) }
    }

    override fun onRadioBuffering(buffering: Boolean) {
        if (_state.value.source != Source.RADIO) return
        _state.update { it.copy(isLoading = buffering) }
    }

    override fun onRadioTitle(title: String?) {
        if (_state.value.source != Source.RADIO) return
        _state.update { it.copy(radioTitle = title) }
    }

    override fun onRadioError(message: String) {
        if (_state.value.source != Source.RADIO) return
        say("Stanica trenutno ne radi. Odaberi drugu.")
        _state.update { it.copy(isPlaying = false, isLoading = false) }
    }

    fun applyOrigin(origin: String) {
        identityErrors = 0
        web.reload(effectiveOrigin(origin))
    }

    private var identityErrors = 0
    private var autoOriginSwitches = 0

    /** YouTube ne prihvaća trenutnu adresu playera — prijeđi na sljedeću i ponovi pjesmu. */
    private fun switchOriginAndRetry() {
        identityErrors = 0
        autoOriginSwitches++
        val cur = effectiveOrigin()
        val next = originChoices[(originChoices.indexOf(cur) + 1).mod(originChoices.size)]
        Log.w(TAG, "YouTube odbija player s adrese $cur — prelazim na $next")
        store.updateSettings { it.copy(playerOrigin = if (next == appOrigin) "" else next) }
        slotVideo[0] = null
        slotVideo[1] = null
        web.reload(next)
        say("Prilagođavam YouTube player…")
        val entry = _state.value.current ?: return
        playJob?.cancel()
        playJob = scope.launch {
            delay(400) // da se stranica playera počne ponovno učitavati prije naredbe
            beginOnSlot(entry, Transition.CUT)
        }
    }

    companion object {
        private const val TAG = "JukeboxYT"
        private const val MAX_ALTERNATIVES = 2
        private const val START_TIMEOUT_MS = 30_000L
        private const val STALL_NUDGE_MS = 8_000L
        private const val STALL_TIMEOUT_MS = 25_000L
        private const val PREKID_FADE_MS = 4000
        private const val AUTO_BATCH = 12
        private const val CROSSFADE_LEAD_SEC = 3
        private const val SLEEP_FADE_MS = 12_000L
    }
}
