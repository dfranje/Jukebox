package hr.thestala.jukebox.player

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject

/**
 * Skriveni WebView s dva službena YouTube IFrame playera (assets/yt_player.html).
 * Zvuk ide kroz YouTubeov vlastiti player — kao u staroj web verziji jukeboxa.
 */
@SuppressLint("SetJavaScriptEnabled")
class YtWebPlayer(context: Context, origin: String, private val listener: Listener) {

    interface Listener {
        fun onPlayerReady(slot: Int)
        fun onPlayerState(slot: Int, state: Int, videoId: String?)
        fun onPlayerError(slot: Int, code: Int, videoId: String?)
        fun onPlayerTick(slot: Int, position: Double, duration: Double, state: Int, videoId: String?)
        fun onApiError()
    }

    companion object {
        const val UNSTARTED = -1
        const val ENDED = 0
        const val PLAYING = 1
        const val PAUSED = 2
        const val BUFFERING = 3
        const val CUED = 5
        private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{6,20}$")
    }

    private val main = Handler(Looper.getMainLooper())
    val ready = booleanArrayOf(false, false)
    @Volatile var apiFailed = false
        private set

    val webView: WebView = WebView(context.applicationContext).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        // "; wv" u user-agentu neki YouTube embedovi odbijaju — predstavi se kao obični Chrome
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

    private var origin: String = origin

    init {
        load()
    }

    private fun load() {
        ready[0] = false; ready[1] = false
        apiFailed = false
        val html = webView.context.assets.open("yt_player.html").bufferedReader().use { it.readText() }
        val base = origin.trimEnd('/') + "/"
        webView.loadDataWithBaseURL(base, html, "text/html", "utf-8", null)
    }

    /** Ponovno učitaj playere (npr. nakon promjene "origin" postavke ili ako API nije stigao). */
    fun reload(newOrigin: String? = null) {
        if (newOrigin != null) origin = newOrigin
        main.post { load() }
    }

    private fun js(code: String) = main.post { webView.evaluateJavascript(code, null) }

    fun isReady(slot: Int) = ready.getOrElse(slot) { false }

    fun load(slot: Int, videoId: String, startSec: Double, volume: Int) {
        if (!VIDEO_ID.matches(videoId)) return
        js("jbLoad($slot,'$videoId',$startSec,${volume.coerceIn(0, 100)})")
    }

    fun play(slot: Int) = js("jbPlay($slot)")
    fun pause(slot: Int) = js("jbPause($slot)")
    fun stop(slot: Int) = js("jbStop($slot)")
    fun seek(slot: Int, sec: Double) = js("jbSeek($slot,$sec)")
    fun volume(slot: Int, v: Int) = js("jbVol($slot,${v.coerceIn(0, 100)})")
    /** Prikaži player [slot] preko cijelog WebViewa (-1 = oba jedan do drugog, kad je skriven). */
    fun show(slot: Int) = js("jbShow(${slot.coerceIn(-1, 1)})")

    private var ticks = 0

    private inner class Bridge {
        @JavascriptInterface
        fun onEvent(type: String, payload: String) {
            if (type != "tick" || (++ticks % 20 == 0)) Log.i("JukeboxYT", "$type $payload")
            val o = runCatching { JSONObject(payload) }.getOrNull() ?: JSONObject()
            val slot = o.optInt("slot", -1)
            val vid = o.optString("vid", "").takeIf { it.isNotBlank() && it != "null" }
            main.post {
                when (type) {
                    "ready" -> {
                        if (slot in 0..1) ready[slot] = true
                        listener.onPlayerReady(slot)
                    }
                    "state" -> listener.onPlayerState(slot, o.optInt("state", UNSTARTED), vid)
                    "error" -> listener.onPlayerError(slot, o.optInt("code", -1), vid)
                    "tick" -> listener.onPlayerTick(slot, o.optDouble("t", 0.0), o.optDouble("d", 0.0), o.optInt("s", UNSTARTED), vid)
                    "apierror" -> { apiFailed = true; listener.onApiError() }
                    "notready" -> listener.onPlayerError(slot, -2, vid)
                }
            }
        }
    }
}
