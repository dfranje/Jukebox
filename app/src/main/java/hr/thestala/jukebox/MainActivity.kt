package hr.thestala.jukebox

import android.media.AudioManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.JukeboxRoot
import hr.thestala.jukebox.ui.theme.JukeboxTheme

class MainActivity : ComponentActivity() {

    private val container get() = (application as JukeboxApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // ekran u "man caveu" ne smije se sam ugasiti dok jukebox radi
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // tipke za glasnoću uvijek mijenjaju glasnoću glazbe
        volumeControlStream = AudioManager.STREAM_MUSIC
        hideSystemBars()

        val state = AppState(container)
        setContent {
            JukeboxTheme {
                JukeboxRoot(state)
            }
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
