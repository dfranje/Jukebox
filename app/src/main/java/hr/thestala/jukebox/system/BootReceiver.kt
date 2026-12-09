package hr.thestala.jukebox.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import hr.thestala.jukebox.JukeboxApp

/**
 * Nakon uključivanja boxa (i nakon nadogradnje aplikacije) pokreće proces,
 * a time i nadzor Bluetooth pojačala — i kad Jukebox još nije početni zaslon.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as? JukeboxApp)?.container?.bt?.start()
    }
}
