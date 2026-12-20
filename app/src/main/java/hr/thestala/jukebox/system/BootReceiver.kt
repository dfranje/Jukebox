package hr.thestala.jukebox.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import hr.thestala.jukebox.JukeboxApp
import hr.thestala.jukebox.shared.UpdateRelaunch

/**
 * Nakon uključivanja boxa (i nakon nadogradnje aplikacije) pokreće proces,
 * a time i nadzor Bluetooth pojačala — i kad Jukebox još nije početni zaslon.
 *
 * Nakon nadogradnje Jukebox i ponovno otvori: Android ga ugasi dok ga mijenja i za to
 * vrijeme otvori stari launcher, na kojem bi inače ostao.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as? JukeboxApp)?.container?.bt?.start()
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            UpdateRelaunch.relaunchAsync(this, context) { i -> rootStart(context.packageName, i) }
        }
    }

    /**
     * Android 10+ nije dopustio otvaranje iz pozadine: na rootanom boxu ga otvori root
     * (i dopusti "Prikaz iznad drugih aplikacija", da sljedeći put prođe i bez roota).
     * Samo do Androida 11 — tamo Jukebox i nadogradnju instalira preko roota pa root ne pita ništa novo.
     */
    private suspend fun rootStart(pkg: String, i: Intent) {
        if (Build.VERSION.SDK_INT >= 31 || !Root.available()) return
        val target = i.component?.let { "-n ${Root.quote(it.flattenToShortString())}" }
            ?: "-a android.intent.action.MAIN -c android.intent.category.HOME ${Root.quote(pkg)}"
        Root.run(
            """
            appops set ${Root.quote(pkg)} SYSTEM_ALERT_WINDOW allow
            am start $target
            """.trimIndent(),
            timeoutMs = 4_000,
        )
    }
}
