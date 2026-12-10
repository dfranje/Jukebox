package hr.thestala.jukebox.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import hr.thestala.jukebox.AppContainer
import hr.thestala.jukebox.core.model.Track

sealed interface Screen {
    data object Home : Screen
    data object Genres : Screen
    data object Artists : Screen
    data object Albums : Screen
    data object Playlists : Screen
    data object TopHits : Screen
    data object Favorites : Screen
    data object Radio : Screen
    data object NowPlaying : Screen
    data object Settings : Screen
    data object Search : Screen
    data class Genre(val key: String) : Screen
    data class Artist(val browseId: String?, val name: String) : Screen
    data class Album(val browseId: String, val title: String) : Screen
    data class YtPlaylist(val browseId: String, val title: String) : Screen
    data class LocalPlaylist(val id: Long) : Screen
    data class RadioList(val key: String, val title: String) : Screen
    data object RadioCountries : Screen
    data object Bluetooth : Screen
    data object Apps : Screen
}

enum class SearchMode { MUSIC, RADIO }

/** Zahtjev za upis teksta preko ekranske tipkovnice (npr. naziv playliste). */
data class TextRequest(val title: String, val initial: String = "", val onDone: (String) -> Unit)

/** Pitanje "jesi siguran?" prije brisanja ili dodavanja više pjesama ([danger] = crveni gumb). */
data class ConfirmRequest(
    val title: String,
    val text: String,
    val action: String,
    val danger: Boolean = true,
    val onConfirm: () -> Unit,
)

class AppState(val c: AppContainer) {
    val stack = mutableStateListOf<Screen>(Screen.Home)
    val current: Screen get() = stack.last()

    /** Koji je gumb u bočnom izborniku aktivan. */
    val root: Screen get() = stack.first()

    fun open(s: Screen) {
        keyboardVisible = keyboardVisible && s == Screen.Search
        if (stack.last() != s) stack.add(s)
    }

    fun goRoot(s: Screen) {
        keyboardVisible = false
        stack.clear()
        stack.add(s)
        searchMode = if (s == Screen.Radio) SearchMode.RADIO else SearchMode.MUSIC
    }

    fun back(): Boolean {
        if (confirmRequest != null) { confirmRequest = null; return true }
        if (textRequest != null) { textRequest = null; return true }
        if (trackDialog != null) { trackDialog = null; return true }
        if (karaokeOpen) { karaokeOpen = false; return true }
        if (keyboardVisible) { keyboardVisible = false; return true }
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
            return true
        }
        if (stack.last() != Screen.Home) {
            goRoot(Screen.Home)
            return true
        }
        return false
    }

    // ---------------------------------------------------------------- pretraga
    var query by mutableStateOf("")
    var keyboardVisible by mutableStateOf(false)
    var searchMode by mutableStateOf(SearchMode.MUSIC)

    fun startSearch() {
        searchMode = if (root == Screen.Radio || current is Screen.RadioList || current == Screen.RadioCountries) SearchMode.RADIO else SearchMode.MUSIC
        keyboardVisible = true
        if (current != Screen.Search) {
            if (stack.size > 1 && stack.last() == Screen.Search) return
            stack.add(Screen.Search)
        }
    }

    // ---------------------------------------------------------------- sustav (postavlja MainActivity)
    /** Zatraži Android dozvole; callback dobiva jesu li sve odobrene. */
    var requestPermissions: ((Array<String>, (Boolean) -> Unit) -> Unit)? = null
    /** Sistemski dijalog "postavi kao početni zaslon" (bez roota). */
    var requestHomeRole: (() -> Unit)? = null
    /** Povećava se pri svakom povratku u aplikaciju — ekrani ponovno čitaju stanje sustava. */
    var systemTick by mutableIntStateOf(0)

    /** Karaoke ekran preko cijelog sučelja (karaoke način je u playeru; ovo je samo prikaz). */
    var karaokeOpen by mutableStateOf(false)

    /** Uključi karaoke i otvori karaoke ekran. */
    fun startKaraoke(track: Track? = null) {
        if (track != null) c.player.karaokeNow(track) else c.player.setKaraoke(true)
        keyboardVisible = false
        karaokeOpen = true
    }

    /** Dijagnostika: YouTube player vidljiv u kutu ekrana (inače je skriven iza sučelja). */
    var showPlayer by mutableStateOf(false)

    // ---------------------------------------------------------------- dijalozi
    var trackDialog by mutableStateOf<Track?>(null)
    var textRequest by mutableStateOf<TextRequest?>(null)
    var textValue by mutableStateOf("")

    fun askText(req: TextRequest) {
        textValue = req.initial
        textRequest = req
    }

    var confirmRequest by mutableStateOf<ConfirmRequest?>(null)

    fun confirm(req: ConfirmRequest) {
        confirmRequest = req
    }

    var toast by mutableStateOf<String?>(null)
    var toastId by mutableStateOf(0)

    fun toast(msg: String) {
        toast = msg
        toastId++
    }
}
