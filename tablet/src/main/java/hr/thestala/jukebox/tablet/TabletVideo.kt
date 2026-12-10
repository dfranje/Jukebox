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
 * Utišani YouTube player na tabletu (assets/tablet_player.html). Prikazuje isti video
 * koji svira box i drži ga u koraku s boxom; zvuk ide samo s boxa.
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
        const val PLAYING = 1
        const val BUFFERING = 3
        private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{6,20}$")
    }
}
