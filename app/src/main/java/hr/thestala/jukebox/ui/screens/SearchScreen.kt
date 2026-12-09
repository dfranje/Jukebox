package hr.thestala.jukebox.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hr.thestala.jukebox.core.model.SearchResults
import hr.thestala.jukebox.core.model.Track
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.SearchMode
import hr.thestala.jukebox.ui.components.Chip
import hr.thestala.jukebox.ui.components.Message
import hr.thestala.jukebox.ui.components.PillButton
import hr.thestala.jukebox.ui.load
import hr.thestala.jukebox.ui.playAll
import hr.thestala.jukebox.ui.theme.ts
import kotlinx.coroutines.delay

private enum class Tab(val label: String) { ALL("Sve"), SONGS("Pjesme"), VIDEOS("Video"), ARTISTS("Izvođači"), ALBUMS("Albumi"), PLAYLISTS("Playliste") }

@Composable
fun SearchScreen(state: AppState) {
    var debounced by remember { mutableStateOf(state.query.trim()) }
    LaunchedEffect(state.query) {
        if (state.query.isBlank()) {
            debounced = ""
        } else {
            delay(500)
            debounced = state.query.trim()
        }
    }
    var tab by rememberSaveable { mutableStateOf(Tab.ALL) }
    val radioMode = state.searchMode == SearchMode.RADIO

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            PageTitle(state, if (radioMode) "Traži radio" else "Pretraga", debounced.ifBlank { null }?.let { "\"$it\"" }) {
                Chip("Glazba", !radioMode) { state.searchMode = SearchMode.MUSIC }
                Chip("Radio", radioMode) { state.searchMode = SearchMode.RADIO }
            }
        }
        if (debounced.length < 2) {
            item {
                Message(
                    if (radioMode) "Upiši naziv stanice, grada ili žanra (npr. \"Otvoreni\", \"Split\", \"rock\")."
                    else "Upiši naziv pjesme, izvođača ili albuma.\nUvijek se prvo nudi verzija \"Pjesma\", a video verzija samo ako nje nema.",
                )
            }
            return@LazyColumn
        }

        if (radioMode) {
            radioResults(state, debounced)
        } else {
            item {
                Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (t in Tab.entries) Chip(t.label, tab == t) { tab = t }
                }
            }
            musicResults(state, debounced, tab)
        }
        item { Spacer(Modifier.height(30.dp)) }
    }
}

private fun LazyListScope.radioResults(state: AppState, q: String) {
    item(key = "radio-$q") {
        val res = load("radiosearch", q) { state.c.repo.stations("search:$q") }
        Loaded(res, empty = { it.isEmpty() }, emptyText = "Nema stanica za \"$q\".") { list ->
            CardGrid(list.take(60)) { st, m -> StationCard(state, st, list, m) }
        }
    }
}

private fun LazyListScope.musicResults(state: AppState, q: String, tab: Tab) {
    item(key = "music-$q-$tab") {
        val res = load("search", q) { state.c.repo.search(q) }
        Loaded(res, empty = { it.isEmpty }, emptyText = "Ništa nije pronađeno za \"$q\".") { r ->
            MusicResults(state, r, tab)
        }
    }
}

@Composable
private fun MusicResults(state: AppState, r: SearchResults, tab: Tab) {
    androidx.compose.foundation.layout.Column {
        when (tab) {
            Tab.ALL -> {
                if (r.artists.isNotEmpty()) {
                    Heading("Izvođači")
                    CardRow(state, r.artists.take(10))
                }
                if (r.songs.isNotEmpty()) {
                    SongsBlock(state, "Pjesme", r.songs.take(8), r.songs)
                }
                if (r.albums.isNotEmpty()) {
                    Heading("Albumi")
                    CardRow(state, r.albums.take(12))
                }
                if (r.videos.isNotEmpty()) {
                    SongsBlock(
                        state,
                        if (r.songs.isEmpty()) "Video verzije" else "Video verzije (pri puštanju se traži verzija \"Pjesma\")",
                        r.videos.take(5),
                        null,
                    )
                }
                if (r.playlists.isNotEmpty()) {
                    Heading("Playliste")
                    CardRow(state, r.playlists.take(12))
                }
            }
            Tab.SONGS -> if (r.songs.isEmpty()) Message("Nema verzija \"Pjesma\" — pogledaj karticu Video.") else SongsBlock(state, "Pjesme", r.songs, r.songs)
            Tab.VIDEOS -> if (r.videos.isEmpty()) Message("Nema videa.") else SongsBlock(state, "Video", r.videos, null)
            Tab.ARTISTS -> if (r.artists.isEmpty()) Message("Nema izvođača.") else CardGrid(r.artists) { a, m -> ItemCard(state, a, m) }
            Tab.ALBUMS -> if (r.albums.isEmpty()) Message("Nema albuma.") else CardGrid(r.albums) { a, m -> ItemCard(state, a, m) }
            Tab.PLAYLISTS -> if (r.playlists.isEmpty()) Message("Nema playlista.") else CardGrid(r.playlists) { p, m -> ItemCard(state, p, m) }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = ts(25.sp, FontWeight.Bold), modifier = Modifier.padding(top = 18.dp, bottom = 12.dp))
}

@Composable
private fun SongsBlock(state: AppState, title: String, shown: List<Track>, all: List<Track>?) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = ts(25.sp, FontWeight.Bold), modifier = Modifier.weight(1f))
        if (all != null && all.size > 1) {
            PillButton("Pusti sve", Icons.Rounded.PlayArrow, height = 46.dp) { state.playAll(all) }
        }
    }
    for ((i, t) in shown.withIndex()) {
        SongRow(state, t, index = i + 1)
    }
    Spacer(Modifier.width(1.dp).height(4.dp))
}
