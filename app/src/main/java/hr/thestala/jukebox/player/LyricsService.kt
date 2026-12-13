package hr.thestala.jukebox.player

import hr.thestala.jukebox.core.lyrics.LyricsRepo
import hr.thestala.jukebox.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Tekst pjesme koja svira. Čim pjesma krene, tekst se sam potraži u pozadini;
 * pjesma se zbog toga nikad ne prekida. Gumb "Tekst" postoji tek kad je tekst pronađen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsService(
    scope: CoroutineScope,
    private val player: PlaybackManager,
    private val repo: LyricsRepo,
    private val store: Store,
) {
    private val _lyrics = MutableStateFlow<LyricsRepo.Lyrics?>(null)
    /** Tekst pjesme koja svira (null = još se traži ili ga nema). */
    val lyrics: StateFlow<LyricsRepo.Lyrics?> = _lyrics

    private val _loading = MutableStateFlow(false)
    /** Tekst za pjesmu koja svira upravo se traži. */
    val loading: StateFlow<Boolean> = _loading

    private val _open = MutableStateFlow(false)
    /** Tekst je otvoren (tablet ga prati; na boxu se prikazuje samo ako nije onlyOnTablet). */
    val open: StateFlow<Boolean> = _open

    private val _onlyOnTablet = MutableStateFlow(false)
    /** Tekst je otvoren dok je tablet bio spojen: prikazuje se samo na tabletu, ne na boxu. */
    val onlyOnTablet: StateFlow<Boolean> = _onlyOnTablet

    /** onTablet: gdje se tekst prikazuje odlučuje se pri otvaranju (spojen tablet -> samo na tabletu). */
    fun setOpen(v: Boolean, onTablet: Boolean = false) {
        _onlyOnTablet.value = v && onTablet
        _open.value = v
    }

    init {
        scope.launch {
            player.state
                .map { s -> if (s.source == PlaybackManager.Source.YOUTUBE) s.current?.track else null }
                .distinctUntilChanged { a, b -> a?.videoId == b?.videoId }
                .collectLatest { song ->
                    if (song == null) {
                        _lyrics.value = null
                        _loading.value = false
                        return@collectLatest
                    }
                    val hit = repo.cached(song.videoId)
                    _lyrics.value = hit
                    if (hit == null) {
                        _loading.value = true
                        try {
                            _lyrics.value = repo.forTrack(song)
                        } finally {
                            _loading.value = false
                        }
                    }
                    // tekst sljedeće pjesme unaprijed, da gumb bude spreman čim ona krene
                    delay(5000)
                    player.queue.value.firstOrNull()?.track?.let { next ->
                        if (next.isSong && repo.cached(next.videoId) == null) repo.forTrack(next)
                    }
                }
        }
    }

    /** Pomak teksta (ms, + = tekst kasni) za pjesmu koja svira. */
    fun offsetMs(s: PlaybackManager.State = player.state.value): Int =
        s.current?.track?.videoId?.let { store.lyricsOffsets.value[it] } ?: 0

    fun adjustOffset(deltaMs: Int) {
        val vid = player.state.value.current?.track?.videoId ?: return
        val now = store.lyricsOffsets.value[vid] ?: 0
        store.setLyricsOffset(vid, (now + deltaMs).coerceIn(-30_000, 30_000))
    }

    /** Pozicija za tekst: pozicija playera umanjena za pomak. */
    fun lyricsPositionMs(): Long = player.livePositionMs() - offsetMs()
}
