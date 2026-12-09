package hr.thestala.jukebox

import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import hr.thestala.jukebox.core.model.Track
import hr.thestala.jukebox.core.model.TrackKind
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.JukeboxRoot
import hr.thestala.jukebox.ui.theme.JukeboxTheme

class MainActivity : ComponentActivity() {

    private val container get() = (application as JukeboxApp).container
    private lateinit var state: AppState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // ekran u "man caveu" ne smije se sam ugasiti dok jukebox radi
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // tipke za glasnoću uvijek mijenjaju glasnoću glazbe
        volumeControlStream = AudioManager.STREAM_MUSIC
        hideSystemBars()

        state = AppState(container)
        handleIntent(intent)
        setContent {
            JukeboxTheme {
                JukeboxRoot(state)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** "adb shell am start ... --ez debug_player true" prikaže YouTube player (dijagnostika). */
    private fun handleIntent(intent: Intent?) {
        if (intent?.hasExtra("debug_player") == true) {
            state.showPlayer = intent.getBooleanExtra("debug_player", false)
        }
        // "--es debug_play <videoId>": pusti točno taj video (provjera playera)
        intent?.getStringExtra("debug_play")?.let { id ->
            container.player.playNow(Track(id, "Test $id", kind = TrackKind.SONG))
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onStart() {
        super.onStart()
        container.player.foreground = true
    }

    override fun onStop() {
        container.player.foreground = false
        super.onStop()
    }
}
