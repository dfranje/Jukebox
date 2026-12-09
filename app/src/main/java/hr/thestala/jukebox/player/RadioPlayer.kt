package hr.thestala.jukebox.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.metadata.icy.IcyInfo
import hr.thestala.jukebox.core.model.Station

/**
 * Internet radio preko ExoPlayera (Media3). Stream se pušta izravno — bez proxyja.
 * Naslov pjesme koja trenutno ide čita se iz ICY metapodataka streama.
 */
@OptIn(UnstableApi::class)
class RadioPlayer(context: Context, private val listener: Listener) {

    interface Listener {
        fun onRadioPlaying(playing: Boolean)
        fun onRadioBuffering(buffering: Boolean)
        fun onRadioTitle(title: String?)
        fun onRadioError(message: String)
    }

    private val httpFactory = DefaultHttpDataSource.Factory()
        .setUserAgent("TheStalaJukebox/1.0")
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(12_000)
        .setReadTimeoutMs(20_000)

    val exo: ExoPlayer = ExoPlayer.Builder(context.applicationContext)
        .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            /* handleAudioFocus = */ false,
        )
        .build()

    var station: Station? = null
        private set

    init {
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = listener.onRadioPlaying(isPlaying)

            override fun onPlaybackStateChanged(state: Int) {
                listener.onRadioBuffering(state == Player.STATE_BUFFERING)
            }

            override fun onMetadata(metadata: Metadata) {
                for (i in 0 until metadata.length()) {
                    val e = metadata.get(i)
                    if (e is IcyInfo) {
                        val t = e.title?.trim()?.trim('-', ' ')?.takeIf { it.isNotBlank() }
                        listener.onRadioTitle(t)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                listener.onRadioError(error.errorCodeName)
            }
        })
    }

    fun play(s: Station, volume: Float = 1f) {
        station = s
        exo.volume = volume
        exo.setMediaItem(MediaItem.fromUri(s.url))
        exo.prepare()
        exo.playWhenReady = true
        listener.onRadioTitle(null)
    }

    fun setVolume(v: Float) {
        exo.volume = v.coerceIn(0f, 1f)
    }

    val volume: Float get() = exo.volume

    fun resume() {
        if (station == null) return
        if (exo.playbackState == Player.STATE_IDLE || exo.playbackState == Player.STATE_ENDED) {
            station?.let { play(it, exo.volume) }
        } else exo.play()
    }

    fun stop() {
        exo.stop()
        exo.clearMediaItems()
    }

    val isPlaying: Boolean get() = exo.isPlaying
}
