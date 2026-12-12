package hr.thestala.jukebox.tablet

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Jukebox Ekran: tablet koji uvijek pokazuje što svira na Jukeboxu, a kad pjesma ima
 * tekst, i tekst (ili utišani video). Sam pronađe box na istoj mreži.
 */
class MainActivity : ComponentActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var link: BoxLink
    private var videoOrNull: TabletVideo? = null

    /** WebView se stvara tek kad zatreba (utišani video uz tekst). */
    private val video: TabletVideo
        get() = videoOrNull ?: TabletVideo(this).also { videoOrNull = it }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideBars()

        link = BoxLink(this, scope)
        applyIntent(intent)
        link.start()

        setContent { TabletApp(link, videoProvider = { video }) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntent(intent)
    }

    /** "--es host 192.168.1.20" (za testiranje / CI): spoji se na tu adresu umjesto traženja. */
    private fun applyIntent(i: Intent?) {
        val host = i?.getStringExtra("host")?.trim()
        if (!host.isNullOrBlank()) {
            Log.i(BoxLink.TAG, "adresa iz intenta: $host")
            link.sessionHost = host
            link.reconnect()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    private fun hideBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onStop() {
        super.onStop()
        videoOrNull?.stop()
    }

    override fun onDestroy() {
        link.stop()
        scope.cancel()
        videoOrNull?.destroy()
        videoOrNull = null
        super.onDestroy()
    }
}
