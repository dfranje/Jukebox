package hr.thestala.jukebox.tablet

import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import hr.thestala.jukebox.shared.Launcher

/**
 * Jukebox Ekran kao početni zaslon tableta: tablet ga sam otvori kad se upali, a tipka
 * Home vraća u njega. Ostale aplikacije i postavke tableta otvaraju se iz postavki.
 * Mora se stvoriti u onCreate (prije nego se aktivnost pokrene).
 */
class TabletHome(private val activity: ComponentActivity) {

    /** Poveća se kad se Jukebox Ekran vrati na ekran (ponovno provjeri je li početni zaslon). */
    var tick by mutableIntStateOf(0)
        private set

    /** Poveća se na svaku tipku Home dok je Jukebox Ekran početni zaslon (zatvori dijaloge). */
    var homePresses by mutableIntStateOf(0)
        private set

    private var requestedAt = 0L

    private val roleRequest = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        tick++
        // Android zahtjev odbije sam, bez prozora (npr. nakon dva "Odustani"): otvori postavke
        if (!isHome() && SystemClock.elapsedRealtime() - requestedAt < 800) changeHome()
    }

    fun isHome(): Boolean = Launcher.isDefaultHome(activity)

    /** Android 10+: sistemski prozor za odabir; stariji: izbornik "Uvijek" ili postavke početnog zaslona. */
    fun requestHome() {
        Launcher.homeRoleIntent(activity)?.let { intent ->
            requestedAt = SystemClock.elapsedRealtime()
            if (runCatching { roleRequest.launch(intent) }.isSuccess) return
        }
        // početni zaslon još nije odabran: Android ponudi izbor s "Uvijek"
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val current = runCatching { activity.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull()
        if (current?.activityInfo?.packageName == "android" && Launcher.open(activity, home)) return
        changeHome()
    }

    fun changeHome() {
        if (!Launcher.openHomeSettings(activity)) toast("Postavke početnog zaslona se ne mogu otvoriti")
    }

    fun openTabletSettings() {
        if (!Launcher.openDeviceSettings(activity)) toast("Postavke tableta se ne mogu otvoriti")
    }

    fun apps(): List<Launcher.AppEntry> = Launcher.drawerApps(activity)

    fun open(app: Launcher.AppEntry) {
        if (!Launcher.open(activity, app.intent)) toast("${app.label} se ne može otvoriti")
    }

    fun openAppInfo(app: Launcher.AppEntry) {
        if (!Launcher.openAppInfo(activity, app.pkg)) toast("Podaci o aplikaciji se ne mogu otvoriti")
    }

    internal fun onResume() {
        tick++
    }

    internal fun onHomePressed() {
        homePresses++
    }

    private fun toast(text: String) = Toast.makeText(activity, text, Toast.LENGTH_LONG).show()
}
