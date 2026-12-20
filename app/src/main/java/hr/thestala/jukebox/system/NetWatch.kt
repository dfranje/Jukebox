package hr.thestala.jukebox.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Ima li box mrežu s izlazom na internet. Odmah nakon paljenja boxa Wi-Fi još nije
 * spojen pa sve što se tada učita (top lista, albumi…) ne uspije; ekrani to prate i
 * sami pokušaju ponovno čim se mreža pojavi (vidi ui/Load.kt).
 *
 * Androidova provjera "validated" se namjerno ne koristi: na nekim boxovima nikad ne uspije.
 */
object NetWatch {
    private const val TAG = "JukeboxNet"

    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online

    private var started = false

    fun start(ctx: Context) {
        if (started) return
        started = true
        val cm = ctx.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return
        _online.value = current(cm)
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    set(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
                }

                override fun onLost(network: Network) {
                    set(current(cm))
                }
            })
        }.onFailure { Log.w(TAG, "praćenje mreže: $it") }
    }

    private fun set(v: Boolean) {
        if (_online.value != v) Log.i(TAG, if (v) "mreža je tu" else "nema mreže")
        _online.value = v
    }

    private fun current(cm: ConnectivityManager): Boolean = runCatching {
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)
}
