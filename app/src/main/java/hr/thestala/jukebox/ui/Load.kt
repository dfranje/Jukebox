package hr.thestala.jukebox.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import hr.thestala.jukebox.core.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

/** Učitaj podatke u pozadini; ponovno se učitava kad se promijeni neki od ključeva ili na "Pokušaj ponovno". */
@Composable
fun <T> load(vararg keys: Any?, block: suspend () -> T): Loader<T> {
    var attempt by remember(*keys) { mutableIntStateOf(0) }
    val st by produceState<Load<T>>(Load.Loading, *keys, attempt) {
        value = Load.Loading
        value = try {
            Load.Ok(withContext(Dispatchers.Default) { block() })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Load.Err(errorText(e))
        }
    }
    return Loader(st) { attempt++ }
}

// ---------------------------------------------------------------- zajedničke radnje

/** Dodir na pjesmu = dodaj u red (ako ništa ne svira, kreće odmah). */
fun AppState.tapTrack(t: Track) {
    toast(c.player.enqueue(t))
}

fun AppState.playAll(tracks: List<Track>, shuffle: Boolean = false) {
    if (tracks.isEmpty()) {
        toast("Nema pjesama")
        return
    }
    c.player.playAll(tracks, shuffle)
    toast(if (shuffle) "Pušteno izmiješano (${tracks.size})" else "Pušteno: ${tracks.size} pjesama")
}

fun AppState.enqueueAll(tracks: List<Track>) {
    if (tracks.isEmpty()) {
        toast("Nema pjesama")
        return
    }
    c.player.enqueueAll(tracks)
    toast("Dodano u red: ${tracks.size}")
}

fun AppState.openArtist(name: String, browseId: String?) {
    open(Screen.Artist(browseId, name))
}
