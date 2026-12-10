package hr.thestala.jukebox.player

import hr.thestala.jukebox.core.lyrics.LyricsRepo
import hr.thestala.jukebox.core.model.Track
import hr.thestala.jukebox.core.yt.YtMusic
import hr.thestala.jukebox.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Karaoke: tekst pjesme koja svira (dok je karaoke uključen) i odluka što
 * karaoke ekran prikazuje — video (karaoke video s tekstom u slici) ili naš tekst.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KaraokeService(
    scope: CoroutineScope,
    private val player: PlaybackManager,
    private val lyricsRepo: LyricsRepo,
    private val store: Store,
) {
    private val _lyrics = MutableStateFlow<LyricsRepo.Lyrics?>(null)
    /** Tekst pjesme koja svira (null = nema ili karaoke nije uključen). */
    val lyrics: StateFlow<LyricsRepo.Lyrics?> = _lyrics

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    init {
        scope.launch {
            player.state
                .map { s -> if (s.karaoke && s.source == PlaybackManager.Source.YOUTUBE) s.current?.track else null }
                .distinctUntilChanged { a, b -> a?.videoId == b?.videoId }
                .collectLatest { song ->
                    if (song == null) {
                        _lyrics.value = null
                        _loading.value = false
                        return@collectLatest
                    }
                    _lyrics.value = lyricsRepo.cached(song.videoId)
                    if (_lyrics.value == null) {
                        _loading.value = true
                        _lyrics.value = lyricsRepo.forTrack(song)
                        _loading.value = false
                    }
                }
        }
    }

    /** "video" ili "lyrics" za zadano stanje playera. */
    fun effectiveView(
        s: PlaybackManager.State = player.state.value,
        hasLyrics: Boolean = _lyrics.value != null || _loading.value,
    ): String {
        s.karaokeView?.let { return it }
        val k = s.current?.karaokeTrack
        if (k != null && hasLyricsInVideo(k)) return VIDEO
        return if (hasLyrics) LYRICS else VIDEO
    }

    /** Karaoke videi (i "lyrics" videi) obično imaju tekst u slici. */
    fun hasLyricsInVideo(t: Track): Boolean {
        val n = YtMusic.norm(t.title + " " + t.artistText)
        return "karaoke" in n || "lyrics" in n || "tekst" in n
    }

    /** Pomak teksta (ms, + = tekst kasni) za video koji svira. */
    fun offsetMs(s: PlaybackManager.State = player.state.value): Int =
        s.current?.playTrack?.videoId?.let { store.lyricsOffsets.value[it] } ?: 0

    fun adjustOffset(deltaMs: Int) {
        val vid = player.state.value.current?.playTrack?.videoId ?: return
        val now = store.lyricsOffsets.value[vid] ?: 0
        store.setLyricsOffset(vid, (now + deltaMs).coerceIn(-30_000, 30_000))
    }

    /** Pozicija za tekst: pozicija playera umanjena za pomak. */
    fun lyricsPositionMs(): Long = player.livePositionMs() - offsetMs()

    companion object {
        const val VIDEO = "video"
        const val LYRICS = "lyrics"
    }
}
