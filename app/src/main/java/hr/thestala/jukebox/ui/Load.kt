package hr.thestala.jukebox.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import hr.thestala.jukebox.core.model.Track
import hr.thestala.jukebox.data.isEmptyResult
import hr.thestala.jukebox.system.NetWatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/** Stanje učitavanja podataka za ekran. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ok<T>(val value: T) : Load<T>
    data class Err(val message: String) : Load<Nothing>
}

class Loader<T>(val state: Load<T>, val retry: () -> Unit) {
    val value: T? get() = (state as? Load.Ok<T>)?.value
}

/** Greška čiju poruku treba prikazati korisniku točno kako je napisana. */
class UserError(message: String) : Exception(message)

fun errorText(e: Throwable): String = when (e) {
    is UserError -> e.message ?: "Greška"
    is IOException -> "Nema veze s internetom ili poslužitelj ne odgovara."
    else -> "Nešto je pošlo po krivu (${e.message ?: e::class.simpleName})."
}

/**
 * Učitaj podatke u pozadini; ponovno se učitava kad se promijeni neki od ključeva ili na "Pokušaj ponovno".
 *
 * Ako ne uspije (ili stigne prazno), pokuša sam ponovno: čim se box spoji na mrežu
 * (npr. odmah nakon paljenja Wi-Fi još nije spojen), a inače nakon 3, 6, 12… s
 * (najviše minutu). Prazan rezultat dok mreža radi pokuša se još nekoliko puta
 * (nakon nestanka struje router se često pali sporije od boxa: Wi-Fi je tu, internet još ne).
 */
@Composable
fun <T> load(vararg keys: Any?, block: suspend () -> T): Loader<T> {
    var attempt by remember(*keys) { mutableIntStateOf(0) }
    val st by produceState<Load<T>>(Load.Loading, *keys, attempt) {
        value = Load.Loading
        var fails = 0
        var emptyTries = 0
        while (true) {
            val wasOnline = NetWatch.online.value
            val r: Load<T> = try {
                Load.Ok(withContext(Dispatchers.Default) { block() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Load.Err(errorText(e))
            }
            value = r
            val offline = !wasOnline || !NetWatch.online.value
            when {
                r is Load.Ok && !isEmptyResult(r.value) -> return@produceState
                r is Load.Ok && !offline && ++emptyTries > EMPTY_RETRIES -> return@produceState
            }
            fails++
            if (offline) {
                // pričekaj mrežu (s gornjom granicom, za svaki slučaj) i daj joj trenutak da proradi
                withTimeoutOrNull(RETRY_MAX_MS) { NetWatch.online.first { it } }
                delay(1_500)
            } else {
                delay((RETRY_FIRST_MS shl (fails - 1).coerceAtMost(5)).coerceAtMost(RETRY_MAX_MS))
            }
        }
    }
    return Loader(st) { attempt++ }
}

private const val RETRY_FIRST_MS = 3_000L
private const val RETRY_MAX_MS = 60_000L
private const val EMPTY_RETRIES = 6

// ---------------------------------------------------------------- zajedničke radnje

/** Dodir na pjesmu = dodaj u red (ako ništa ne svira, kreće odmah). */
/** Dodir na pjesmu uvijek otvara dijalog (Dodaj u red / Pusti sljedeće / Pusti odmah …) — ništa se ne dodaje slučajnim dodirom. */
fun AppState.tapTrack(t: Track) {
    trackDialog = t
}

private fun pjesama(n: Int) = when {
    n % 10 == 1 && n % 100 != 11 -> "$n pjesma"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "$n pjesme"
    else -> "$n pjesama"
}

/** "Pusti sve": ako nešto već svira, prvo pita (trenutna pjesma se prekida). */
fun AppState.playAll(tracks: List<Track>, shuffle: Boolean = false) {
    if (tracks.isEmpty()) {
        toast("Nema pjesama")
        return
    }
    val go = {
        c.player.playAll(tracks, shuffle)
        toast(if (shuffle) "Pušteno izmiješano: ${pjesama(tracks.size)}" else "Pušteno: ${pjesama(tracks.size)}")
    }
    val s = c.player.state.value
    if (s.isPlaying || s.current != null) {
        confirm(
            ConfirmRequest(
                title = if (shuffle) "Pustiti izmiješano?" else "Pustiti odmah?",
                text = "${pjesama(tracks.size)} kreće odmah, trenutna pjesma se prekida. Pjesme koje su već u redu ostaju iza njih.",
                action = "Pusti",
                danger = false,
                onConfirm = go,
            ),
        )
    } else go()
}

/** Skupno dodavanje u red uvijek traži potvrdu. */
fun AppState.enqueueAll(tracks: List<Track>) {
    if (tracks.isEmpty()) {
        toast("Nema pjesama")
        return
    }
    confirm(
        ConfirmRequest(
            title = "Dodati u red?",
            text = "${pjesama(tracks.size)} dodaje se na kraj reda \"Sljedeće\".",
            action = "Dodaj u red",
            danger = false,
        ) {
            c.player.enqueueAll(tracks)
            toast("Dodano u red: ${pjesama(tracks.size)}")
        },
    )
}

fun AppState.openArtist(name: String, browseId: String?) {
    open(Screen.Artist(browseId, name))
}
