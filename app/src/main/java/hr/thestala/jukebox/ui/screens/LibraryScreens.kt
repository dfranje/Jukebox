package hr.thestala.jukebox.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.ConfirmRequest
import hr.thestala.jukebox.ui.Screen
import hr.thestala.jukebox.ui.TextRequest
import hr.thestala.jukebox.ui.components.MediaCard
import hr.thestala.jukebox.ui.components.Message
import hr.thestala.jukebox.ui.components.PillButton
import hr.thestala.jukebox.ui.components.tap
import hr.thestala.jukebox.ui.load
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts

// =====================================================================
// PLAYLISTE
// =====================================================================
@Composable
fun PlaylistsScreen(state: AppState) {
    val store = state.c.store
    val mine by store.playlists.collectAsState()
    val featured = load("featured-playlists") { state.c.repo.featuredPlaylists() }

    fun newPlaylist() = state.askText(TextRequest("Naziv nove playliste") { name ->
        store.savePlaylist(name, emptyList())
        state.toast("Playlista \"$name\" je napravljena")
    })

    fun saveQueue() {
        val ps = state.c.player.state.value
        val tracks = listOfNotNull(ps.current?.track) + state.c.player.queue.value.map { it.track }
        if (tracks.isEmpty()) {
            state.toast("Red je prazan")
            return
        }
        state.askText(TextRequest("Spremi red kao playlistu") { name ->
            store.savePlaylist(name, tracks.distinctBy { it.videoId })
            state.toast("Spremljeno: \"$name\" (${tracks.size})")
        })
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            PageTitle(state, "Playliste") {
                PillButton("Nova playlista", Icons.Rounded.Add, primary = true) { newPlaylist() }
                PillButton("Spremi red", Icons.Rounded.Save) { saveQueue() }
            }
        }
        item { Text("Moje playliste", style = ts(27.sp, FontWeight.Bold), modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)) }
        item {
            if (mine.isEmpty()) {
                Message("Još nemaš svojih playlista.\nNapravi novu ili spremi trenutni red čekanja.")
            } else {
                CardGrid(mine) { pl, m ->
                    MediaCard(
                        pl.name,
                        "${pl.tracks.size} pjesama",
                        pl.tracks.firstOrNull()?.thumbnail,
                        m,
                        width = null,
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    ) { state.open(Screen.LocalPlaylist(pl.id)) }
                }
            }
        }
        item { Text("Istaknute playliste", style = ts(27.sp, FontWeight.Bold), modifier = Modifier.padding(top = 26.dp, bottom = 12.dp)) }
        item {
            Loaded(featured, empty = { it.isEmpty() }) { list -> CardGrid(list) { p, m -> ItemCard(state, p, m) } }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun LocalPlaylistScreen(state: AppState, id: Long) {
    val store = state.c.store
    val all by store.playlists.collectAsState()
    val pl = all.firstOrNull { it.id == id }
    if (pl == null) {
        Column {
            PageTitle(state, "Playlista")
            Message("Playlista ne postoji (možda je obrisana).")
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            PageTitle(state, pl.name, "${pl.tracks.size} pjesama") {
                PillButton("Preimenuj", Icons.Rounded.Edit) {
                    state.askText(TextRequest("Novi naziv playliste", pl.name) { store.renamePlaylist(pl.id, it) })
                }
                PillButton("Obriši", Icons.Rounded.DeleteOutline, danger = true) {
                    state.confirm(ConfirmRequest("Obriši playlistu?", "Playlista \"${pl.name}\" bit će trajno obrisana.", "Obriši") {
                        store.deletePlaylist(pl.id)
                        state.back()
                        state.toast("Playlista je obrisana")
                    })
                }
            }
        }
        if (pl.tracks.isEmpty()) {
            item { Message("Playlista je prazna.\nDodaj pjesme preko ⋮ izbornika pored pjesme.") }
        } else {
            item {
                DetailHeader(pl.tracks.first().thumbnail, pl.name, "${pl.tracks.size} pjesama") {
                    PlayButtons(state, { pl.tracks })
                }
                Spacer(Modifier.height(12.dp))
            }
            items(pl.tracks.size, key = { "lp$it" }) { i ->
                val t = pl.tracks[i]
                SongRow(state, t, index = i + 1, extra = {
                    SmallIconButton(Icons.Rounded.Close) {
                        store.removeFromPlaylist(pl.id, t.videoId)
                        state.toast("Maknuto iz playliste")
                    }
                })
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// =====================================================================
// FAVORITI
// =====================================================================
@Composable
fun FavoritesScreen(state: AppState) {
    val store = state.c.store
    val favs by store.favorites.collectAsState()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            PageTitle(state, "Favoriti", if (favs.isEmpty()) null else "${favs.size} pjesama") {
                if (favs.isNotEmpty()) PlayButtons(state, { favs })
            }
        }
        if (favs.isEmpty()) {
            item { Message("Još nema favorita.\nDodirni ♡ u donjoj traci dok pjesma svira ili u izborniku ⋮ pored pjesme.") }
        } else {
            items(favs.size, key = { "f" + favs[it].videoId }) { i ->
                val t = favs[i]
                SongRow(state, t, index = i + 1, extra = {
                    SmallIconButton(Icons.Rounded.Favorite, tint = Color(0xFFFF5C8A)) {
                        state.confirm(ConfirmRequest("Makni iz favorita?", "\"${t.title}\" — ${t.artistText}", "Makni") {
                            store.toggleFavorite(t)
                        })
                    }
                })
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun SmallIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color = JB.Text3, onClick: () -> Unit) {
    Box(Modifier.size(52.dp).clip(CircleShape).tap(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp))
    }
}
