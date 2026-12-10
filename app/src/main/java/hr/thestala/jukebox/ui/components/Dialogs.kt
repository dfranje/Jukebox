package hr.thestala.jukebox.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hr.thestala.jukebox.core.model.Track
import hr.thestala.jukebox.core.model.TrackKind
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.ConfirmRequest
import hr.thestala.jukebox.ui.Screen
import hr.thestala.jukebox.ui.TextRequest
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts
import kotlinx.coroutines.delay

/** Zatamnjena podloga preko cijelog ekrana; dodir izvan dijaloga ga zatvara. */
@Composable
private fun Scrim(onDismiss: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
private fun DialogCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(JB.Panel)
            .border(1.dp, JB.ButtonBorder, RoundedCornerShape(24.dp))
            // dodir unutar kartice ne smije zatvoriti dijalog
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(30.dp),
    ) { content() }
}

// =====================================================================
// PJESMA: radnje
// =====================================================================
@Composable
fun TrackDialog(state: AppState, track: Track) {
    val store = state.c.store
    val favs by store.favorites.collectAsState()
    val playlists by store.playlists.collectAsState()
    var pickPlaylist by remember(track.videoId) { mutableStateOf(false) }
    val close = { state.trackDialog = null }

    Scrim(close) {
        DialogCard(Modifier.width(760.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Artwork(track.thumbnail, Modifier.size(128.dp), RoundedCornerShape(14.dp))
                    Spacer(Modifier.width(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text(track.title, style = ts(28.sp, FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        Text(track.artistText, style = ts(21.sp, color = JB.Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val kindText = when (track.kind) {
                                TrackKind.SONG -> "Pjesma (studijska verzija)"
                                TrackKind.VIDEO -> "Video verzija — pri puštanju se traži verzija \"Pjesma\""
                                TrackKind.UNKNOWN -> ""
                            }
                            Text(
                                listOfNotNull(track.album?.name, track.durationSec?.let { formatTime(it.toDouble()) }, kindText.ifBlank { null })
                                    .joinToString("  •  "),
                                style = ts(16.sp, color = JB.Text3),
                                maxLines = 2,
                            )
                        }
                    }
                    Box(Modifier.size(56.dp).clip(RoundedCornerShape(28.dp)).tap(onClick = close), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, null, tint = JB.Text2, modifier = Modifier.size(30.dp))
                    }
                }
                Spacer(Modifier.height(26.dp))

                if (!pickPlaylist) {
                    val isFav = favs.any { it.videoId == track.videoId }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        PillButton("Dodaj u red", Icons.AutoMirrored.Rounded.QueueMusic, Modifier.weight(1f), primary = true, height = 72.dp) {
                            state.toast(state.c.player.enqueue(track)); close()
                        }
                        PillButton("Pusti sljedeće", Icons.Rounded.SkipNext, Modifier.weight(1f), height = 72.dp) {
                            state.toast(state.c.player.playNext(track)); close()
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        PillButton("Pusti odmah", Icons.Rounded.PlayArrow, Modifier.weight(1f), height = 64.dp) {
                            state.c.player.playNow(track); close()
                        }
                        PillButton("Karaoke", Icons.Rounded.Mic, Modifier.weight(1f), height = 64.dp) {
                            close(); state.startKaraoke(track)
                        }
                        PillButton(
                            "Favorit",
                            if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            Modifier.weight(1f),
                            height = 64.dp,
                        ) {
                            store.toggleFavorite(track)
                            state.toast(if (isFav) "Maknuto iz favorita" else "Dodano u favorite")
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    val artist = track.artists.firstOrNull()
                    val album = track.album?.takeIf { it.browseId != null }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        PillButton("Playlista", Icons.AutoMirrored.Rounded.PlaylistAdd, Modifier.weight(1f), height = 64.dp) {
                            pickPlaylist = true
                        }
                        if (artist != null) {
                            PillButton("Izvođač", Icons.Rounded.Person, Modifier.weight(1f), height = 64.dp) {
                                close(); state.open(Screen.Artist(artist.browseId, artist.name))
                            }
                        }
                        if (album != null) {
                            PillButton("Album", Icons.Rounded.Album, Modifier.weight(1f), height = 64.dp) {
                                close(); state.open(Screen.Album(album.browseId!!, album.name))
                            }
                        }
                    }
                } else {
                    Text("Dodaj u playlistu", style = ts(22.sp, FontWeight.Bold))
                    Spacer(Modifier.height(14.dp))
                    LazyColumn(Modifier.heightIn(max = 330.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            PillButton("Nova playlista…", Icons.Rounded.Add, Modifier.fillMaxWidth(), height = 60.dp) {
                                close()
                                state.askText(TextRequest("Naziv nove playliste") { name ->
                                    store.savePlaylist(name, listOf(track))
                                    state.toast("Playlista \"$name\" je spremljena")
                                })
                            }
                        }
                        items(playlists, key = { it.id }) { pl ->
                            val has = pl.tracks.any { it.videoId == track.videoId }
                            PillButton(
                                if (has) "${pl.name}  ✓" else "${pl.name}  (${pl.tracks.size})",
                                Icons.AutoMirrored.Rounded.QueueMusic,
                                Modifier.fillMaxWidth(),
                                height = 60.dp,
                            ) {
                                if (!has) store.addToPlaylist(pl.id, track)
                                state.toast(if (has) "Već je u playlisti" else "Dodano u \"${pl.name}\"")
                                close()
                            }
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
// UPIS TEKSTA (naziv playliste)
// =====================================================================
@Composable
fun TextDialog(state: AppState, req: TextRequest) {
    val close = { state.textRequest = null }
    val done = {
        val v = state.textValue.trim()
        if (v.isNotEmpty()) {
            state.textRequest = null
            req.onDone(v)
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xB3000000)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close)) {
        DialogCard(Modifier.align(Alignment.TopCenter).padding(top = 90.dp).width(820.dp)) {
            Column {
                Text(req.title, style = ts(26.sp, FontWeight.Bold))
                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(70.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(JB.Field)
                        .border(1.dp, JB.Accent.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(state.textValue, style = ts(25.sp), maxLines = 1)
                    Cursor()
                }
            }
        }
        JukeboxKeyboard(
            value = state.textValue,
            onChange = { state.textValue = it.take(60) },
            onDone = done,
            onHide = close,
            doneLabel = "Spremi",
            modifier = Modifier.align(Alignment.BottomCenter).width(1300.dp)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        )
    }
}

// =====================================================================
// POTVRDA
// =====================================================================
@Composable
fun ConfirmDialog(state: AppState, req: ConfirmRequest) {
    val close = { state.confirmRequest = null }
    Scrim(close) {
        DialogCard(Modifier.width(620.dp)) {
            Column {
                Text(req.title, style = ts(27.sp, FontWeight.Bold))
                Spacer(Modifier.height(12.dp))
                Text(req.text, style = ts(19.sp, color = JB.Text2))
                Spacer(Modifier.height(28.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    PillButton("Odustani", null, Modifier.weight(1f), height = 62.dp, onClick = close)
                    PillButton(req.action, null, Modifier.weight(1f), primary = !req.danger, danger = req.danger, height = 62.dp) {
                        close()
                        req.onConfirm()
                    }
                }
            }
        }
    }
}

// =====================================================================
// KRATKA PORUKA (toast)
// =====================================================================
@Composable
fun ToastHost(state: AppState, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    LaunchedEffect(state.toastId) {
        val t = state.toast ?: return@LaunchedEffect
        text = t
        visible = true
        delay(2600)
        visible = false
    }
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(30.dp))
                .background(Color(0xF0262650))
                .border(1.dp, JB.Accent.copy(alpha = 0.6f), RoundedCornerShape(30.dp))
                .padding(horizontal = 34.dp, vertical = 16.dp),
        ) {
            Text(text, style = ts(21.sp, FontWeight.SemiBold))
        }
    }
}
