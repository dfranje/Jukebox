package hr.thestala.jukebox

import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.media.AudioManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import hr.thestala.jukebox.core.model.Track
import hr.thestala.jukebox.core.model.TrackKind
import hr.thestala.jukebox.system.SystemTools
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.Screen
import hr.thestala.jukebox.ui.JukeboxRoot
import hr.thestala.jukebox.ui.theme.JukeboxTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val container get() = (application as JukeboxApp).container
    private lateinit var state: AppState

    private var permissionCallback: ((Boolean) -> Unit)? = null
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        container.bt.onPermissionsChanged()
        permissionCallback?.invoke(res.values.all { it })
        permissionCallback = null
        state.systemTick++
    }
    private val roleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        state.systemTick++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // ekran u "man caveu" ne smije se sam ugasiti dok jukebox radi
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // tipke za glasnoću uvijek mijenjaju glasnoću glazbe
        volumeControlStream = AudioManager.STREAM_MUSIC
        hideSystemBars()

        state = AppState(container)
        state.requestPermissions = { perms, cb ->
            if (perms.isEmpty()) cb(true) else {
                permissionCallback = cb
                runCatching { permissionLauncher.launch(perms) }.onFailure { cb(false) }
            }
        }
        state.requestHomeRole = { requestHomeRole() }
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

    /** Bez roota: sistemski dijalog za odabir početnog zaslona (Android 10+), inače postavke. */
    private fun requestHomeRole() {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                val ok = runCatching { roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME)) }.isSuccess
                if (ok) return
            }
        }
        SystemTools.openHomeSettings(this)
    }

    /** "adb shell am start ... --ez debug_player true" prikaže YouTube player (dijagnostika). */
    private fun handleIntent(intent: Intent?) {
        // tipka Home dok je Jukebox početni zaslon -> natrag na Početnu
        if (intent != null && intent.hasCategory(Intent.CATEGORY_HOME) && intent.action == Intent.ACTION_MAIN && ::state.isInitialized) {
            state.trackDialog = null
            state.confirmRequest = null
            state.textRequest = null
            state.keyboardVisible = false
            state.karaokeOpen = false
            if (state.stack.size > 1 || state.current != Screen.Home) state.goRoot(Screen.Home)
        }
        if (intent?.hasExtra("debug_player") == true) {
            state.showPlayer = intent.getBooleanExtra("debug_player", false)
        }
        // "--es debug_screen bluetooth|apps|settings": otvori ekran (snimke ekrana u CI-ju)
        intent?.getStringExtra("debug_screen")?.let { name ->
            when (name) {
                "bluetooth" -> state.goRoot(Screen.Bluetooth)
                "apps" -> state.goRoot(Screen.Apps)
                "settings" -> state.goRoot(Screen.Settings)
            }
        }
        // "--es debug_karaoke <upit>": prva pjesma iz pretrage kao karaoke (snimke ekrana u CI-ju)
        intent?.getStringExtra("debug_karaoke")?.let { q ->
            container.appScope.launch {
                val t = runCatching { container.yt.searchSongs(q) }.getOrDefault(emptyList()).firstOrNull()
                if (t != null) state.startKaraoke(t)
            }
        }
        // "--ez debug_karaoke_off true": završi karaoke (snimke tableta u CI-ju)
        if (intent?.getBooleanExtra("debug_karaoke_off", false) == true) {
            container.player.setKaraoke(false)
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

    override fun onResume() {
        super.onResume()
        container.bt.refresh()
        state.systemTick++
    }

    override fun onStop() {
        container.player.foreground = false
        super.onStop()
    }
}
