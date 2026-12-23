package hr.thestala.jukebox.tablet

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import hr.thestala.jukebox.shared.Updater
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
    private lateinit var updater: Updater
    private lateinit var home: TabletHome
    @Volatile private var resumed = false
    private var videoOrNull: TabletVideo? = null

    /** WebView se stvara tek kad zatreba (utišani video uz tekst). */
    private val video: TabletVideo
        get() = videoOrNull ?: TabletVideo(this).also { videoOrNull = it }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideBars()

        home = TabletHome(this)
        // kao početni zaslon tipka Natrag ne izlazi iz Jukebox Ekrana (Android bi ga samo ponovno otvorio)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (home.isHome()) return
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        })

        link = BoxLink(this, scope)
        applyIntent(intent)
        link.start()

        // nove verzije s GitHuba: instaliraju se same dok je Jukebox Ekran otvoren
        updater = Updater(
            this,
            scope,
            currentVersion = BuildConfig.VERSION_CODE,
            quietMs = 60_000L,
            canAutoInstall = { resumed },
        ).also { it.start() }

        setContent { TabletApp(link, updater, home, videoProvider = { video }, existingVideo = { videoOrNull }) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // tipka Home dok je Jukebox Ekran početni zaslon
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) home.onHomePressed()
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

    override fun onResume() {
        super.onResume()
        resumed = true
        home.onResume()
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        videoOrNull?.stop()
    }

    override fun onDestroy() {
        updater.stop()
        link.stop()
        scope.cancel()
        videoOrNull?.destroy()
        videoOrNull = null
        super.onDestroy()
    }
}
