package hr.thestala.jukebox.tablet

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import kotlin.math.abs

/**
 * Utišani YouTube player na tabletu (assets/tablet_player.html). Zvuk ide samo s boxa.
 *  - [sync]: isti video koji svira box, u koraku s boxom (uz tekst pjesme)
 *  - [clips]: isječci spota pjesme kao pozadina ekrana "Sada svira"
 */
@SuppressLint("SetJavaScriptEnabled")
class TabletVideo(context: Context) {

    private val main = Handler(Looper.getMainLooper())

    /** Video koji se na tabletu ne može pustiti (npr. zabranjena ugradnja) -> tablet prikaže tekst. */
    var failedVideo by mutableStateOf<String?>(null)
        private set

    /** Player se učitao i spreman je. */
    var ready by mutableStateOf(false)
        private set

    private val origins = listOf(
        "https://hr.thestala.jukebox.tablet",
        "https://www.youtube-nocookie.com",
        "https://localhost",
    )
    private var originIdx = 0
    private var identityErrors = 0

    private var loadedVid: String? = null
    private var lastSeekAt = 0L
    private var lastLoadAt = 0L
    private var tickT = 0.0
    private var tickState = -1
    private var tickAt = 0L
    private var tickVid: String? = null
    /** trajanje videa u playeru (s), 0 dok se ne zna */
    private var tickDuration = 0.0

    val webView: WebView = WebView(context.applicationContext).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.userAgentString = settings.userAgentString.replace("; wv)", ")").replace(" wv", "")
        setBackgroundColor(0xFF000000.toInt())
        isFocusable = false
        isFocusableInTouchMode = false
        webChromeClient = WebChromeClient()
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
        }
        addJavascriptInterface(Bridge(), "Android")
    }

    init {
        load()
    }

    private fun load() {
        ready = false
        loadedVid = null
        val html = webView.context.assets.open("tablet_player.html").bufferedReader().use { it.readText() }
        webView.loadDataWithBaseURL(origins[originIdx] + "/", html, "text/html", "utf-8", null)
    }

    private fun js(code: String) = main.post { webView.evaluateJavascript(code, null) }

    /** Ukloni WebView iz prethodnog roditelja (prije nego ga Compose ponovno ugradi). */
    fun detach(): WebView {
        (webView.parent as? ViewGroup)?.removeView(webView)
        return webView
    }

    /**
     * Pozivati redovito (~2x u sekundi) dok se video prikazuje.
     * [positionSec] je trenutna pozicija pjesme na boxu, [playing] svira li box.
     */
    fun sync(videoId: String?, positionSec: Double, playing: Boolean) {
        if (!ready) return
        val now = SystemClock.elapsedRealtime()
        if (videoId == null || !VIDEO_ID.matches(videoId) || videoId == failedVideo) {
            if (loadedVid != null) { js("tpStop()"); loadedVid = null }
            return
        }
        if (videoId != loadedVid) {
            loadedVid = videoId
            lastLoadAt = now
            lastSeekAt = now
            tickVid = null
            // malo unaprijed: učitavanje traje
            js("tpLoad('$videoId',${"%.2f".format(java.util.Locale.US, positionSec + if (playing) 0.8 else 0.0)},$playing)")
            return
        }
        if (tickVid != videoId || now - tickAt > 3000) return
        val playerT = tickT + if (tickState == PLAYING) (now - tickAt) / 1000.0 else 0.0
        if (playing) {
            if (tickState != PLAYING && tickState != BUFFERING && now - lastLoadAt > 1500) js("tpPlay()")
        } else if (tickState == PLAYING || tickState == BUFFERING) {
            js("tpPause()")
        }
        val drift = abs(playerT - positionSec)
        if (drift > 0.7 && now - lastSeekAt > 3000 && tickState != BUFFERING) {
            lastSeekAt = now
            js("tpSeek(${"%.2f".format(java.util.Locale.US, positionSec + if (playing) 0.3 else 0.0)})")
        }
    }

    fun stop() {
        if (loadedVid != null) { js("tpStop()"); loadedVid = null }
        clipVid = null
        clipVisible = false
    }

    // ------------------------------------------------------------------ isječci spota (pozadina)

    /** Isječak se upravo vidi; inače (učitavanje, skok na sljedeći isječak, pauza) ga pozadina pokrije. */
    var clipVisible by mutableStateOf(false)
        private set

    private var clipVid: String? = null
    private var clipSegs: List<Pair<Double, Double>> = emptyList()
    private var clipIdx = 0
    private var clipSeekAt = 0L
    private var clipHideAt = 0L

    /**
     * Pozivati redovito (~5x u sekundi) dok je pozadina na ekranu: redom pušta [segments]
     * spota [videoId] (prazno = isječci ravnomjerno po spotu), bez zvuka. Kad box pauzira, i ona stane.
     */
    fun clips(videoId: String?, segments: List<Pair<Double, Double>>, playing: Boolean) {
        if (!ready) { clipVisible = false; return }
        val now = SystemClock.elapsedRealtime()
        if (videoId == null || !VIDEO_ID.matches(videoId) || videoId == failedVideo) {
            if (loadedVid != null) { js("tpStop()"); loadedVid = null }
            clipVid = null
            clipVisible = false
            return
        }
        val segs = segments.ifEmpty { evenClips(if (tickVid == videoId) tickDuration else 0.0) }
        if (videoId != clipVid || videoId != loadedVid) {
            clipVid = videoId
            loadedVid = videoId
            clipSegs = segs
            clipIdx = 0
            clipVisible = false
            tickVid = null
            lastLoadAt = now
            clipSeekAt = now
            js("tpLoad('$videoId',${fmt(segs.firstOrNull()?.first ?: 0.0)},true)")
            return
        }
        if (segs != clipSegs) {
            clipSegs = segs
            clipIdx = clipIdx.coerceIn(0, (segs.size - 1).coerceAtLeast(0))
        }
        if (tickVid != videoId || now - tickAt > 3000) return
        if (!playing) {
            clipVisible = false
            if (tickState == PLAYING || tickState == BUFFERING) js("tpPause()")
            return
        }
        if (tickState != PLAYING && tickState != BUFFERING && now - lastLoadAt > 1500 && now - clipSeekAt > 1500) js("tpPlay()")
        // nakon skoka player još par trenutaka javlja staro mjesto
        if (now - clipSeekAt < SEEK_SETTLE_MS) return
        val t = tickT + if (tickState == PLAYING) (now - tickAt) / 1000.0 else 0.0
        val seg = clipSegs.getOrNull(clipIdx)
        if (seg == null) {
            // još se ne zna trajanje (nema ni isječaka s boxa): neka spot ide
            clipVisible = tickState == PLAYING
            return
        }
        if (tickState != ENDED && t >= seg.first - 2.0 && t < seg.second - FADE_S) {
            if (tickState == PLAYING) clipVisible = true
            return
        }
        // kraj isječka (ili još nije stigao do njega): zatamni pa skoči na sljedeći
        if (clipVisible) {
            clipVisible = false
            clipHideAt = now
            return
        }
        if (now - clipHideAt < FADE_MS) return
        if (t >= seg.first - 2.0) clipIdx = (clipIdx + 1) % clipSegs.size
        clipSeekAt = now
        js("tpSeek(${fmt(clipSegs[clipIdx].first)})")
    }

    private fun fmt(v: Double) = "%.2f".format(java.util.Locale.US, v)

    /** Isječci ravnomjerno po spotu (kad box nije poslao najgledanije dijelove). */
    private fun evenClips(duration: Double): List<Pair<Double, Double>> {
        if (duration < 40) return emptyList()
        val lo = maxOf(6.0, duration * 0.06)
        val hi = duration - maxOf(8.0, duration * 0.05)
        val n = 8
        return (0 until n).map { i ->
            val a = lo + (hi - lo - CLIP_S) * (i + 0.5) / n
            a to a + CLIP_S
        }
    }

    fun destroy() {
        runCatching { webView.destroy() }
    }

    private inner class Bridge {
        @JavascriptInterface
        fun onEvent(type: String, payload: String) {
            if (type != "tick") Log.i(TAG, "$type $payload")
            val o = runCatching { JSONObject(payload) }.getOrNull() ?: JSONObject()
            val vid = o.optString("vid", "").takeIf { it.isNotBlank() && it != "null" }
            main.post {
                when (type) {
                    "ready" -> { ready = true; loadedVid = null }
                    "tick" -> {
                        tickT = o.optDouble("t", 0.0)
                        tickState = o.optInt("s", -1)
                        tickAt = SystemClock.elapsedRealtime()
                        tickVid = vid ?: loadedVid
                        tickDuration = o.optDouble("d", 0.0).takeIf { !it.isNaN() } ?: 0.0
                    }
                    "error" -> onError(o.optInt("code", -1), vid ?: loadedVid)
                    "apierror" -> main.postDelayed({ load() }, 10_000)
                }
            }
        }
    }

    private fun onError(code: Int, vid: String?) {
        Log.w(TAG, "greška playera $code za $vid")
        if ((code == 152 || code == 153) && identityErrors < origins.size * 2) {
            // YouTube ne prihvaća "origin" -> probaj sljedeći
            identityErrors++
            originIdx = (originIdx + 1) % origins.size
            Log.i(TAG, "mijenjam origin u ${origins[originIdx]}")
            load()
            return
        }
        if (vid != null) failedVideo = vid
        loadedVid = null
    }

    companion object {
        const val TAG = "JukeboxEkran"
        const val ENDED = 0
        const val PLAYING = 1
        const val BUFFERING = 3
        private const val CLIP_S = 8.0
        /** pozadina pokrije isječak malo prije njegova kraja */
        private const val FADE_S = 0.5
        /** toliko traje zatamnjenje prije skoka (Compose pretapanje je malo kraće) */
        private const val FADE_MS = 500L
        private const val SEEK_SETTLE_MS = 1300L
        private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{6,20}$")
    }
}
