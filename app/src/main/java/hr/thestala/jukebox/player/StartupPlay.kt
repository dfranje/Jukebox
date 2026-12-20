package hr.thestala.jukebox.player

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import hr.thestala.jukebox.data.Repo
import hr.thestala.jukebox.data.Store
import hr.thestala.jukebox.system.BtAmp
import hr.thestala.jukebox.system.NetWatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Nakon uključivanja boxa glazba kreće sama — jednom po paljenju, ne nakon svakog ponovnog
 * pokretanja aplikacije (npr. nakon nadogradnje). Isključuje se u Postavke → Nakon uključivanja.
 *
 * Što svira, redom: ono što je zadnje sviralo (radio stanica ili red čekanja, koji počinje
 * pjesmom koja je svirala kad je box ugašen), inače nedavno slušane pjesme izmiješane, inače
 * top hitovi. Prije toga čeka internet, a ako je odabrano Bluetooth pojačalo uz "Pauziraj dok
 * se ne spoji", i da se pojačalo spoji (glazba ne krene kroz box). Ako u međuvremenu netko
 * sam pusti glazbu, ništa ne radi.
 */
class StartupPlay(
    private val context: Context,
    private val scope: CoroutineScope,
    private val player: PlaybackManager,
    private val bt: BtAmp,
    private val repo: Repo,
    private val store: Store,
) {
    private var job: Job? = null

    /** Zove MainActivity kad je sučelje (a s njim i YouTube player) na ekranu. */
    fun onUiReady() {
        if (job != null) return
        val s = store.settings.value
        if (!s.playOnBoot) return
        val boot = bootId()
        if (boot == s.bootPlayed) return
        Log.i(TAG, "prvo pokretanje nakon paljenja ($boot): glazba kreće sama")
        job = scope.launch {
            try {
                run(boot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "nije uspjelo: $e")
            }
        }
    }

    /** Netko je u međuvremenu sam pustio glazbu (pjesmu ili radio) — tada se ništa ne dira. */
    private fun busy(): Boolean = player.state.value.let { it.isPlaying || it.isLoading || it.current != null || it.station != null }

    private fun done(boot: Long) {
        store.updateSettings { it.copy(bootPlayed = boot) }
    }

    private suspend fun run(boot: Long) {
        // YouTube player (WebView) treba trenutak da se učita
        delay(UI_SETTLE_MS)
        if (busy()) return done(boot)

        val s = store.settings.value
        if (s.btAmpAddress.isNotBlank() && s.btPauseOnDisconnect && bt.status.value.link != BtAmp.Link.CONNECTED) {
            player.announce("Glazba kreće čim se spoji pojačalo")
            val connected = withTimeoutOrNull(AMP_WAIT_MS) { bt.status.first { it.link == BtAmp.Link.CONNECTED } } != null
            if (!connected) {
                Log.i(TAG, "pojačalo se nije spojilo — glazba ne kreće sama")
                return done(boot)
            }
            // A2DP treba trenutak da se zvuk stvarno prebaci na pojačalo
            delay(2_000)
            if (busy()) return done(boot)
        }

        if (!NetWatch.online.value) withTimeoutOrNull(NET_WAIT_MS) { NetWatch.online.first { it } }
        if (busy()) return done(boot)
        done(boot)
        start()
    }

    private suspend fun start() {
        val radio = store.radio.value
        val history = store.history.value.values
        val lastSong = history.maxOfOrNull { it.lastPlayed } ?: 0L
        val station = radio.recent.firstOrNull()
        when {
            station != null && radio.lastPlayedAt > lastSong -> {
                player.announce("Dobrodošli — nastavljam radio ${station.name}")
                player.playStation(station, radio.recent)
            }
            player.queue.value.isNotEmpty() -> {
                player.announce("Dobrodošli — nastavljam glazbu")
                player.togglePlay()
            }
            history.isNotEmpty() -> {
                val recent = history.sortedByDescending { it.lastPlayed }.take(RECENT_SONGS).map { it.track }
                player.announce("Dobrodošli — puštam nedavno slušane pjesme")
                player.playAll(recent, shuffle = true)
            }
            else -> {
                // prvo paljenje uopće: top hitovi (internet je možda tek proradio — par pokušaja)
                for (i in 1..TOP_TRIES) {
                    val list = runCatching { repo.topHits().second }.getOrNull()
                    if (busy()) return
                    if (!list.isNullOrEmpty()) {
                        player.announce("Dobrodošli — puštam top hitove")
                        player.playAll(list, shuffle = true)
                        return
                    }
                    delay(10_000L * i)
                }
            }
        }
    }

    /**
     * Koje je ovo paljenje boxa: Androidov brojač paljenja, a gdje ga nema, vrijeme
     * paljenja u minutama (negativno, da se ne pomiješa s brojačem).
     */
    private fun bootId(): Long {
        val count = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrNull()
        if (count != null && count > 0) return count.toLong()
        return -((System.currentTimeMillis() - SystemClock.elapsedRealtime()) / 60_000L)
    }

    companion object {
        private const val TAG = "JukeboxStartup"
        private const val UI_SETTLE_MS = 4_000L
        /** toliko se najdulje čeka da se pojačalo spoji (npr. upali se kasnije od boxa) */
        private const val AMP_WAIT_MS = 30 * 60_000L
        private const val NET_WAIT_MS = 3 * 60_000L
        private const val RECENT_SONGS = 30
        private const val TOP_TRIES = 6
    }
}
