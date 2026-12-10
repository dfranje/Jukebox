package hr.thestala.jukebox.ui

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import hr.thestala.jukebox.player.KaraokeService
import hr.thestala.jukebox.player.PlaybackManager
import hr.thestala.jukebox.system.SystemTools
import hr.thestala.jukebox.ui.components.ConfirmDialog
import hr.thestala.jukebox.ui.components.JukeboxKeyboard
import hr.thestala.jukebox.ui.components.PlayerBar
import hr.thestala.jukebox.ui.components.QueuePanel
import hr.thestala.jukebox.ui.components.Sidebar
import hr.thestala.jukebox.ui.components.TextDialog
import hr.thestala.jukebox.ui.components.ToastHost
import hr.thestala.jukebox.ui.components.TopBar
import hr.thestala.jukebox.ui.components.TrackDialog
import hr.thestala.jukebox.ui.screens.AlbumsScreen
import hr.thestala.jukebox.ui.screens.AppsScreen
import hr.thestala.jukebox.ui.screens.BluetoothScreen
import hr.thestala.jukebox.ui.screens.makeHome
import hr.thestala.jukebox.ui.screens.ArtistScreen
import hr.thestala.jukebox.ui.screens.ArtistsScreen
import hr.thestala.jukebox.ui.screens.CollectionScreen
import hr.thestala.jukebox.ui.screens.FavoritesScreen
import hr.thestala.jukebox.ui.screens.GenreScreen
import hr.thestala.jukebox.ui.screens.GenresScreen
import hr.thestala.jukebox.ui.screens.HomeScreen
import hr.thestala.jukebox.ui.screens.KaraokeOverlay
import hr.thestala.jukebox.ui.screens.LocalPlaylistScreen
import hr.thestala.jukebox.ui.screens.NowPlayingScreen
import hr.thestala.jukebox.ui.screens.PlaylistsScreen
import hr.thestala.jukebox.ui.screens.RadioCountriesScreen
import hr.thestala.jukebox.ui.screens.RadioListScreen
import hr.thestala.jukebox.ui.screens.RadioScreen
import hr.thestala.jukebox.ui.screens.SearchScreen
import hr.thestala.jukebox.ui.screens.SettingsScreen
import hr.thestala.jukebox.ui.screens.TopHitsScreen
import hr.thestala.jukebox.ui.theme.JB
import kotlinx.coroutines.delay

/**
 * Raspored s dizajna (1672 × 941 dizajn-piksela):
 *  gornja traka 125 · bočni izbornik 226 · sadržaj 1078 · "Sljedeće" 287 · donja traka 113
 */
@Composable
fun JukeboxRoot(state: AppState) {
    BackHandler(enabled = true) { state.back() }

    // poruke playera (npr. "Pjesma nije dostupna, svira druga verzija")
    LaunchedEffect(Unit) {
        state.c.player.messages.collect { state.toast(it) }
    }

    // Prvo pokretanje: ponudi da Jukebox postane početni zaslon boxa (pita se samo jednom).
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        delay(2_500)
        val store = state.c.store
        if (!store.settings.value.homeAsked && !SystemTools.isDefaultHome(ctx)) {
            store.updateSettings { it.copy(homeAsked = true) }
            state.confirm(
                ConfirmRequest(
                    "Jukebox kao početni zaslon?",
                    "Box će se nakon uključivanja odmah otvoriti u Jukeboxu, a tipka Home uvijek vraća u Jukebox. " +
                        "Ostale aplikacije i Android postavke su u Postavke → Početni zaslon.",
                    "Postavi",
                    danger = false,
                ) { state.makeHome(ctx) },
            )
        }
    }

    val holder = rememberSaveableStateHolder()

    // karaoke: kad se prikazuje video, WebView playera seli se na karaoke ekran
    val ps by state.c.player.state.collectAsState()
    val kLyrics by state.c.karaoke.lyrics.collectAsState()
    val kLoading by state.c.karaoke.loading.collectAsState()
    LaunchedEffect(ps.karaoke) { if (!ps.karaoke) state.karaokeOpen = false }
    val karaokeVideo = state.karaokeOpen && ps.karaoke && ps.source == PlaybackManager.Source.YOUTUBE && ps.current != null &&
        state.c.karaoke.effectiveView(ps, hasLyrics = kLyrics != null || kLoading) == KaraokeService.VIDEO
    LaunchedEffect(karaokeVideo) { state.c.player.videoVisible = karaokeVideo }

    Box(Modifier.fillMaxSize().background(JB.Bg)) {
        // Skriveni YouTube player. Mora biti u prozoru (i ne premalen) da bi svirao,
        // ali je prekriven sučeljem pa se ne vidi.
        if (!state.showPlayer && !karaokeVideo) PlayerHost(state, Modifier.size(480.dp, 270.dp))

        Column(Modifier.fillMaxSize().background(JB.Bg)) {
            TopBar(state)
            Row(Modifier.weight(1f).padding(top = 8.dp, bottom = 23.dp)) {
                Spacer(Modifier.width(14.dp))
                Sidebar(state)
                Spacer(Modifier.width(31.dp))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    // svaki ekran u povijesti pamti svoje stanje (npr. dokle je pomaknut popis)
                    val key = "${state.stack.size}:${state.current}"
                    holder.SaveableStateProvider(key) { ScreenContent(state, state.current) }
                }
                Spacer(Modifier.width(21.dp))
                QueuePanel(state)
                Spacer(Modifier.width(15.dp))
            }
            PlayerBar(state)
        }

        // ekranska tipkovnica za tražilicu
        AnimatedVisibility(
            visible = state.keyboardVisible && state.textRequest == null,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            JukeboxKeyboard(
                value = state.query,
                onChange = { state.query = it.take(80) },
                onDone = { state.keyboardVisible = false },
                onHide = { state.keyboardVisible = false },
                modifier = Modifier
                    .width(1300.dp)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            )
        }

        // dijagnostika: player vidljiv u kutu (iznad sučelja)
        if (state.showPlayer) {
            PlayerHost(state, Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 130.dp).size(480.dp, 270.dp))
        }

        if (state.karaokeOpen) KaraokeOverlay(state, video = karaokeVideo)

        state.trackDialog?.let { TrackDialog(state, it) }
        state.textRequest?.let { TextDialog(state, it) }
        state.confirmRequest?.let { ConfirmDialog(state, it) }

        ToastHost(state, Modifier.align(Alignment.BottomCenter).padding(bottom = 140.dp))
    }
}

/** WebView s YouTube playerom (jedan jedini; premješta se kad se prikaže/sakrije). */
@Composable
fun PlayerHost(state: AppState, modifier: Modifier) {
    AndroidView(
        factory = {
            val wv = state.c.player.web.webView
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv
        },
        modifier = modifier,
    )
}

@Composable
private fun ScreenContent(state: AppState, screen: Screen) {
    when (screen) {
        Screen.Home -> HomeScreen(state)
        Screen.Genres -> GenresScreen(state)
        Screen.Artists -> ArtistsScreen(state)
        Screen.Albums -> AlbumsScreen(state)
        Screen.Playlists -> PlaylistsScreen(state)
        Screen.TopHits -> TopHitsScreen(state)
        Screen.Favorites -> FavoritesScreen(state)
        Screen.Radio -> RadioScreen(state)
        Screen.NowPlaying -> NowPlayingScreen(state)
        Screen.Settings -> SettingsScreen(state)
        Screen.Search -> SearchScreen(state)
        Screen.RadioCountries -> RadioCountriesScreen(state)
        is Screen.Genre -> GenreScreen(state, screen.key)
        is Screen.Artist -> ArtistScreen(state, screen.browseId, screen.name)
        is Screen.Album -> CollectionScreen(state, screen.browseId, screen.title, isAlbum = true)
        is Screen.YtPlaylist -> CollectionScreen(state, screen.browseId, screen.title, isAlbum = false)
        is Screen.LocalPlaylist -> LocalPlaylistScreen(state, screen.id)
        is Screen.RadioList -> RadioListScreen(state, screen.key, screen.title)
        Screen.Bluetooth -> BluetoothScreen(state)
        Screen.Apps -> AppsScreen(state)
    }
}
