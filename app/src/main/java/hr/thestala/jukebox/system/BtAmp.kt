package hr.thestala.jukebox.system

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import hr.thestala.jukebox.data.Store
import hr.thestala.jukebox.player.PlaybackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.reflect.InvocationTargetException

/**
 * Bluetooth pojačalo: zvuk ide preko Bluetootha (A2DP) na pojačalo.
 *
 *  - odabir i uparivanje uređaja
 *  - nadzor veze: kad pojačalo nestane (ugašeno, smetnje), pokušava se ponovno spojiti
 *    (5 s, 10 s, 20 s … najviše svake minute), a kad je Bluetooth ugašen, uključuje se
 *  - dok pojačala nema glazba se (po želji) pauzira i nastavlja kad se ono vrati
 *
 * Spajanje "na zahtjev" Android dopušta samo sistemskim (povlaštenim) aplikacijama —
 * zato se Jukebox instalira kao sistemska aplikacija (Postavke → Sistemska aplikacija). Kao obična
 * aplikacija i dalje vidi stanje, pauzira/nastavlja, a pojačalo se spaja u postavkama Androida.
 *
 * Sve se poziva na glavnoj niti.
 */
@SuppressLint("MissingPermission")
class BtAmp(
    private val context: Context,
    private val scope: CoroutineScope,
    private val store: Store,
    private val player: PlaybackManager,
) {
    data class Dev(val address: String, val name: String, val bonded: Boolean, val audio: Boolean)

    enum class Link { NOT_SET, BT_OFF, DISCONNECTED, CONNECTING, CONNECTED }

    data class Status(
        val available: Boolean = false,
        val enabled: Boolean = false,
        val permission: Boolean = true,
        val privileged: Boolean = false,
        val link: Link = Link.NOT_SET,
        val ampName: String = "",
        val ampAddress: String = "",
        /** drugi spojeni audio uređaji (npr. slušalice) */
        val otherAudio: List<String> = emptyList(),
        val discovering: Boolean = false,
        val pairing: Boolean = false,
        val message: String? = null,
        val nextRetryAt: Long = 0L,
        val attempts: Int = 0,
    )

    private val adapter: BluetoothAdapter? = runCatching {
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    }.getOrNull()

    private val _status = MutableStateFlow(Status(available = adapter != null))
    val status: StateFlow<Status> = _status

    private val _bonded = MutableStateFlow<List<Dev>>(emptyList())
    val bonded: StateFlow<List<Dev>> = _bonded

    private val _found = MutableStateFlow<List<Dev>>(emptyList())
    val found: StateFlow<List<Dev>> = _found

    private var a2dp: BluetoothA2dp? = null
    private val kick = Channel<Unit>(Channel.CONFLATED)
    private var started = false
    private var connectingSince = 0L
    private var pendingAmp: String? = null
    private var pausedByBt = false
    private var resetBackoff = false
    private var lastEnableTry = 0L
    private var lastSecurityError = false
    private var discoveryStop: Job? = null

    private val settings get() = store.settings.value

    // =====================================================================
    // POKRETANJE
    // =====================================================================
    fun start() {
        if (started || adapter == null) return
        started = true
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_NAME_CHANGED)
            addAction(BluetoothDevice.ACTION_PAIRING_REQUEST)
        }
        runCatching { ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED) }
            .onFailure { Log.w(TAG, "receiver: $it") }
        connectProxy()
        refresh()
        scope.launch { watchdog() }
        // novo pojačalo ili promjena postavki -> odmah provjeri
        scope.launch {
            store.settings.map { Triple(it.btAmpAddress, it.btAutoReconnect, it.btPauseOnDisconnect) }
                .distinctUntilChanged()
                .collect {
                    resetBackoff = true
                    refresh()
                    kick.trySend(Unit)
                }
        }
    }

    // =====================================================================
    // DOZVOLE
    // =====================================================================
    private fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    fun hasConnectPermission() = Build.VERSION.SDK_INT < 31 || granted(Manifest.permission.BLUETOOTH_CONNECT)

    private fun hasScanPermission() =
        if (Build.VERSION.SDK_INT >= 31) granted(Manifest.permission.BLUETOOTH_SCAN)
        else granted(Manifest.permission.ACCESS_FINE_LOCATION)

    /** Dozvole koje treba zatražiti od korisnika (prazno = sve je u redu). */
    fun missingPermissions(): Array<String> {
        val all = if (Build.VERSION.SDK_INT >= 31) {
            listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        return all.filterNot(::granted).toTypedArray()
    }

    fun onPermissionsChanged() {
        connectProxy()
        refresh()
        kick.trySend(Unit)
    }

    // =====================================================================
    // STANJE
    // =====================================================================
    private fun connectProxy() {
        val ad = adapter ?: return
        if (a2dp != null || !hasConnectPermission()) return
        runCatching {
            ad.getProfileProxy(
                context,
                object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                        if (profile == BluetoothProfile.A2DP) {
                            a2dp = proxy as? BluetoothA2dp
                            refresh()
                            kick.trySend(Unit)
                        }
                    }

                    override fun onServiceDisconnected(profile: Int) {
                        if (profile == BluetoothProfile.A2DP) {
                            a2dp = null
                            refresh()
                        }
                    }
                },
                BluetoothProfile.A2DP,
            )
        }.onFailure { Log.w(TAG, "A2DP proxy: $it") }
    }

    private fun BluetoothDevice.safeName(): String =
        runCatching { name }.getOrNull()?.takeIf { it.isNotBlank() } ?: address

    private fun BluetoothDevice.isAudio(): Boolean = runCatching {
        val c = bluetoothClass ?: return@runCatching false
        c.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO ||
            c.hasService(BluetoothClass.Service.AUDIO) ||
            c.hasService(BluetoothClass.Service.RENDER)
    }.getOrDefault(false)

    private fun BluetoothDevice.toDev() = Dev(
        address,
        safeName(),
        runCatching { bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false),
        isAudio(),
    )

    fun refresh() {
        val ad = adapter ?: return
        val perm = hasConnectPermission()
        val enabled = runCatching { ad.isEnabled }.getOrDefault(false)
        val addr = settings.btAmpAddress
        if (perm && enabled) {
            _bonded.value = runCatching { ad.bondedDevices.orEmpty().map { it.toDev() } }.getOrDefault(emptyList())
                .sortedWith(compareByDescending<Dev> { it.audio }.thenBy { it.name.lowercase() })
        }
        val connected = if (perm) runCatching { a2dp?.connectedDevices.orEmpty() }.getOrDefault(emptyList()) else emptyList()
        val ampConnected = addr.isNotBlank() && connected.any { it.address.equals(addr, ignoreCase = true) }
        val now = System.currentTimeMillis()
        val link = when {
            addr.isBlank() -> Link.NOT_SET
            !enabled -> Link.BT_OFF
            ampConnected -> Link.CONNECTED
            connectingSince > 0 && now - connectingSince < 20_000 -> Link.CONNECTING
            else -> Link.DISCONNECTED
        }
        if (ampConnected) connectingSince = 0
        _status.update {
            it.copy(
                available = true,
                enabled = enabled,
                permission = perm,
                privileged = granted("android.permission.BLUETOOTH_PRIVILEGED"),
                link = link,
                ampName = settings.btAmpName.ifBlank { addr },
                ampAddress = addr,
                otherAudio = connected.filterNot { d -> d.address.equals(addr, ignoreCase = true) }.map { d -> d.safeName() },
                discovering = runCatching { ad.isDiscovering }.getOrDefault(false),
                pairing = pendingAmp != null,
                message = if (link == Link.CONNECTED) null else it.message,
            )
        }
    }

    private fun msg(m: String?) = _status.update { it.copy(message = m) }

    // =====================================================================
    // NADZOR VEZE
    // =====================================================================
    private suspend fun watchdog() {
        var backoff = 5_000L
        var lastAttempt = 0L
        var attempts = 0
        while (true) {
            refresh()
            val s = settings
            val st = _status.value
            val now = System.currentTimeMillis()
            if (resetBackoff) {
                resetBackoff = false
                backoff = 5_000L
                lastAttempt = 0L
                attempts = 0
            }
            val wantAmp = s.btAmpAddress.isNotBlank() && s.btAutoReconnect && st.permission
            var sleep = 30_000L
            if (wantAmp) {
                when (st.link) {
                    Link.CONNECTED -> {
                        backoff = 5_000L
                        attempts = 0
                    }
                    Link.BT_OFF -> {
                        if (now - lastEnableTry > 30_000) tryEnable()
                        sleep = 10_000L
                    }
                    Link.DISCONNECTED -> {
                        if (now - lastAttempt >= backoff) {
                            lastAttempt = now
                            attempts++
                            Log.i(TAG, "ponovno spajanje pojačala (pokušaj $attempts, sljedeći za ${backoff * 2 / 1000} s)")
                            connectNow(manual = false)
                            backoff = (backoff * 2).coerceAtMost(60_000L)
                        }
                        sleep = (lastAttempt + backoff - now).coerceIn(1_000L, 60_000L)
                    }
                    Link.CONNECTING -> sleep = 5_000L
                    Link.NOT_SET -> {}
                }
            }
            _status.update {
                it.copy(
                    nextRetryAt = if (wantAmp && st.link == Link.DISCONNECTED) lastAttempt + backoff else 0L,
                    attempts = attempts,
                )
            }
            withTimeoutOrNull(sleep) { kick.receive() }
        }
    }

    private fun tryEnable() {
        lastEnableTry = System.currentTimeMillis()
        val ad = adapter ?: return
        @Suppress("DEPRECATION")
        val ok = runCatching { ad.enable() }.getOrDefault(false)
        Log.i(TAG, "uključi Bluetooth: $ok")
        if (!ok) scope.launch { Root.run("svc bluetooth enable 2>/dev/null || cmd bluetooth_manager enable 2>/dev/null") }
    }

    /** Spoji odabrano pojačalo sada. [manual] = korisnik je dodirnuo "Spoji". */
    fun connectNow(manual: Boolean = true) {
        val ad = adapter ?: return
        val addr = settings.btAmpAddress.takeIf { it.isNotBlank() } ?: return
        if (!hasConnectPermission()) { msg("Potrebna je dozvola za Bluetooth."); return }
        if (!runCatching { ad.isEnabled }.getOrDefault(false)) {
            msg("Bluetooth je isključen — uključujem…")
            tryEnable()
            return
        }
        if (manual) resetBackoff = true
        val dev = runCatching { ad.getRemoteDevice(addr) }.getOrNull() ?: return
        if (runCatching { dev.bondState }.getOrDefault(BluetoothDevice.BOND_NONE) != BluetoothDevice.BOND_BONDED) {
            if (manual) pair(dev) else msg("Pojačalo nije upareno — odaberi ga ponovno.")
            return
        }
        runCatching { if (ad.isDiscovering) ad.cancelDiscovery() }
        connectingSince = System.currentTimeMillis()
        val ok = connectProfiles(ad, dev)
        if (!ok) {
            connectingSince = 0
            msg(
                if (lastSecurityError) "Android ne dopušta običnoj aplikaciji da sama spoji pojačalo. Instaliraj Jukebox kao sistemsku aplikaciju (Postavke → Sistemska aplikacija) ili spoji pojačalo u Android postavkama."
                else "Spajanje nije uspjelo — pojačalo je možda ugašeno. Pokušavam ponovno.",
            )
        } else msg(null)
        refresh()
    }

    private fun connectProfiles(ad: BluetoothAdapter, dev: BluetoothDevice): Boolean {
        var security = false
        fun attempt(name: String, block: () -> Any?): Boolean = try {
            val r = block()
            Log.i(TAG, "$name -> $r")
            r == true || r == 0
        } catch (e: InvocationTargetException) {
            if (e.cause is SecurityException) security = true
            Log.w(TAG, "$name: ${e.cause}")
            false
        } catch (e: SecurityException) {
            security = true
            Log.w(TAG, "$name: $e")
            false
        } catch (e: Exception) {
            Log.w(TAG, "$name: $e")
            false
        }

        val proxy = a2dp
        val intType = Int::class.javaPrimitiveType
        // A2DP za ovaj uređaj "dopušten" -> i Android ga sam spaja kad se pojavi
        if (proxy != null) {
            if (Build.VERSION.SDK_INT >= 30) {
                attempt("setConnectionPolicy") {
                    BluetoothA2dp::class.java.getMethod("setConnectionPolicy", BluetoothDevice::class.java, intType).invoke(proxy, dev, 100)
                }
            } else {
                attempt("setPriority") {
                    BluetoothA2dp::class.java.getMethod("setPriority", BluetoothDevice::class.java, intType).invoke(proxy, dev, 100)
                }
            }
        }
        var ok = false
        if (Build.VERSION.SDK_INT >= 31) {
            ok = attempt("connectAllEnabledProfiles") {
                BluetoothAdapter::class.java.getMethod("connectAllEnabledProfiles", BluetoothDevice::class.java).invoke(ad, dev)
            }
        }
        if (!ok && proxy != null) {
            ok = attempt("a2dp.connect") {
                BluetoothA2dp::class.java.getMethod("connect", BluetoothDevice::class.java).invoke(proxy, dev)
            }
        }
        lastSecurityError = security && !ok
        return ok
    }

    // =====================================================================
    // ODABIR / UPARIVANJE / TRAŽENJE
    // =====================================================================
    fun selectAmp(d: Dev) {
        store.updateSettings { it.copy(btAmpAddress = d.address, btAmpName = d.name) }
        resetBackoff = true
        msg(null)
        val ad = adapter ?: return
        val dev = runCatching { ad.getRemoteDevice(d.address) }.getOrNull() ?: return
        if (runCatching { dev.bondState }.getOrDefault(BluetoothDevice.BOND_NONE) == BluetoothDevice.BOND_BONDED) connectNow(manual = true)
        else pair(dev)
    }

    fun forgetAmp() {
        store.updateSettings { it.copy(btAmpAddress = "", btAmpName = "") }
        pendingAmp = null
        pausedByBt = false
        msg(null)
        refresh()
    }

    private fun pair(dev: BluetoothDevice) {
        val ad = adapter ?: return
        runCatching { if (ad.isDiscovering) ad.cancelDiscovery() }
        pendingAmp = dev.address
        val ok = runCatching { dev.createBond() }.getOrDefault(false)
        msg(if (ok) "Uparivanje… ako pojačalo traži PIN, probaj 0000 ili 1234." else "Uparivanje nije pokrenuto — upari pojačalo u Android postavkama.")
        if (!ok) pendingAmp = null
        refresh()
    }

    /** Traženje novih uređaja (30 s). Vraća poruku za korisnika ako nije krenulo. */
    fun startDiscovery(): String? {
        val ad = adapter ?: return "Bluetooth nije dostupan"
        if (!hasScanPermission()) return "Potrebna je dozvola za traženje uređaja."
        if (!runCatching { ad.isEnabled }.getOrDefault(false)) {
            tryEnable()
            return "Bluetooth se uključuje — pokušaj ponovno za nekoliko sekundi."
        }
        _found.value = emptyList()
        runCatching { if (ad.isDiscovering) ad.cancelDiscovery() }
        val ok = runCatching { ad.startDiscovery() }.getOrDefault(false)
        discoveryStop?.cancel()
        discoveryStop = scope.launch {
            delay(30_000)
            runCatching { ad.cancelDiscovery() }
            refresh()
        }
        refresh()
        return if (ok) null
        else if (Build.VERSION.SDK_INT in 29..30) "Traženje nije krenulo — na ovom Androidu mora biti uključena lokacija."
        else "Traženje nije krenulo."
    }

    fun stopDiscovery() {
        runCatching { adapter?.cancelDiscovery() }
        refresh()
    }

    // =====================================================================
    // DOGAĐAJI
    // =====================================================================
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val dev = IntentCompat.getParcelableExtra(i, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            val isAmp = dev != null && dev.address.equals(settings.btAmpAddress, ignoreCase = true)
            when (i.action) {
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> if (isAmp) {
                    onAmpState(
                        i.getIntExtra(BluetoothProfile.EXTRA_STATE, -1),
                        i.getIntExtra(BluetoothProfile.EXTRA_PREVIOUS_STATE, -1),
                    )
                }
                BluetoothDevice.ACTION_FOUND, BluetoothDevice.ACTION_NAME_CHANGED -> if (dev != null) {
                    val d = dev.toDev()
                    if (!d.bonded) _found.update { list -> (list.filterNot { it.address == d.address } + d).sortedWith(compareByDescending<Dev> { it.audio }.thenBy { it.name.lowercase() }) }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> if (dev != null && dev.address == pendingAmp) {
                    when (i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1)) {
                        BluetoothDevice.BOND_BONDED -> {
                            pendingAmp = null
                            _found.update { list -> list.filterNot { it.address == dev.address } }
                            msg("Upareno — spajam…")
                            scope.launch {
                                delay(1_500)
                                connectNow(manual = true)
                            }
                        }
                        BluetoothDevice.BOND_NONE -> {
                            pendingAmp = null
                            msg("Uparivanje nije uspjelo. Stavi pojačalo u način uparivanja i pokušaj ponovno.")
                        }
                    }
                }
                BluetoothDevice.ACTION_PAIRING_REQUEST -> if (dev != null && dev.address == pendingAmp) autoConfirmPairing(dev, i)
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    if (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_ON) {
                        connectProxy()
                        resetBackoff = true
                    }
                }
            }
            refresh()
            kick.trySend(Unit)
        }
    }

    private fun onAmpState(st: Int, prev: Int) {
        when (st) {
            BluetoothProfile.STATE_CONNECTING -> connectingSince = System.currentTimeMillis()
            BluetoothProfile.STATE_CONNECTED -> {
                connectingSince = 0
                resetBackoff = true
                msg(null)
                player.announce("Pojačalo spojeno: ${settings.btAmpName.ifBlank { "Bluetooth" }}")
                if (pausedByBt) {
                    pausedByBt = false
                    // A2DP veza treba trenutak da se zvuk stvarno prebaci
                    scope.launch {
                        delay(1_500)
                        if (!player.state.value.isPlaying) player.togglePlay()
                    }
                }
            }
            BluetoothProfile.STATE_DISCONNECTED -> {
                connectingSince = 0
                if (prev == BluetoothProfile.STATE_CONNECTED || prev == BluetoothProfile.STATE_DISCONNECTING) {
                    val s = settings
                    if (s.btPauseOnDisconnect && player.state.value.isPlaying) {
                        player.togglePlay()
                        pausedByBt = true
                        player.announce("Pojačalo se odspojilo — glazba je pauzirana dok se ne spoji")
                    } else {
                        player.announce("Pojačalo se odspojilo — ponovno spajanje…")
                    }
                    resetBackoff = true
                }
            }
        }
    }

    private fun autoConfirmPairing(dev: BluetoothDevice, i: Intent) {
        val variant = i.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, -1)
        runCatching {
            when (variant) {
                BluetoothDevice.PAIRING_VARIANT_PIN -> dev.setPin("0000".toByteArray())
                BluetoothDevice.PAIRING_VARIANT_PASSKEY_CONFIRMATION, PAIRING_VARIANT_CONSENT -> dev.setPairingConfirmation(true)
                else -> false
            }
        }.onSuccess { Log.i(TAG, "uparivanje (varijanta $variant) potvrđeno: $it") }
            .onFailure { Log.w(TAG, "uparivanje (varijanta $variant): $it") }
    }

    companion object {
        private const val TAG = "JukeboxBT"
        private const val PAIRING_VARIANT_CONSENT = 3
    }
}
