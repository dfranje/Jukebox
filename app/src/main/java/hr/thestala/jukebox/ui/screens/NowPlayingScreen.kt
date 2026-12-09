package hr.thestala.jukebox.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hr.thestala.jukebox.core.model.TrackKind
import hr.thestala.jukebox.player.PlaybackManager
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.Screen
import hr.thestala.jukebox.ui.SearchMode
import hr.thestala.jukebox.ui.components.Artwork
import hr.thestala.jukebox.ui.components.Message
import hr.thestala.jukebox.ui.components.PillButton
import hr.thestala.jukebox.ui.components.SeekBar
import hr.thestala.jukebox.ui.components.formatTime
import hr.thestala.jukebox.ui.components.tap
import hr.thestala.jukebox.ui.enqueueAll
import hr.thestala.jukebox.ui.playAll
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts
import kotlinx.coroutines.launch

@Composable
fun NowPlayingScreen(state: AppState) {
    val pm = state.c.player
    val s by pm.state.collectAsState()
    val scope = rememberCoroutineScope()

    if (s.source == PlaybackManager.Source.RADIO && s.station != null) {
        RadioNowPlaying(state)
        return
    }
    val entry = s.current
    if (entry == null) {
        Column(Modifier.fillMaxSize()) {
            PageTitle(state, "Sada svira")
            Message("Ništa ne svira.\nDodirni bilo koju pjesmu i ona ide u red.")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                PillButton("Pusti top hitove", Icons.Rounded.PlayArrow, primary = true, height = 64.dp) {
                    scope.launch {
                        runCatching { state.c.repo.topHits().second }
                            .onSuccess { state.playAll(it, shuffle = true) }
                            .onFailure { state.toast("Nema veze s internetom") }
                    }
                }
            }
        }
        return
    }
    val t = entry.track
    val favs by state.c.store.favorites.collectAsState()
    val isFav = favs.any { it.videoId == t.videoId }

    Column(Modifier.fillMaxSize()) {
        PageTitle(state, "Sada svira")
        Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Artwork(
                t.thumbnail,
                Modifier
                    .size(470.dp)
                    .shadow(40.dp, RoundedCornerShape(22.dp), ambientColor = JB.Purple, spotColor = JB.Purple),
                RoundedCornerShape(22.dp),
            )
            Spacer(Modifier.width(48.dp))
            Column(Modifier.weight(1f)) {
                KindLabel(t.kind, entry.auto)
                Spacer(Modifier.height(14.dp))
                Text(t.title, style = ts(42.sp, FontWeight.ExtraBold).copy(lineHeight = 48.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                Text(
                    t.artistText,
                    style = ts(26.sp, FontWeight.Medium, JB.Link),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.tap {
                        t.artists.firstOrNull()?.let { a -> state.open(Screen.Artist(a.browseId, a.name)) }
                    },
                )
                t.album?.let { al ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        al.name,
                        style = ts(20.sp, color = JB.Text2),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (al.browseId != null) Modifier.tap { state.open(Screen.Album(al.browseId, al.name)) } else Modifier,
                    )
                }
                Spacer(Modifier.height(30.dp))
                SeekBar(
                    if (s.duration > 0) (s.position / s.duration).toFloat() else 0f,
                    Modifier.fillMaxWidth().height(34.dp),
                    barHeight = 8.dp,
                ) { pm.seekFraction(it) }
                Row(Modifier.fillMaxWidth()) {
                    Text(formatTime(s.position), style = ts(18.sp, color = JB.Text2))
                    Spacer(Modifier.weight(1f))
                    Text(formatTime(s.duration), style = ts(18.sp, color = JB.Text2))
                }
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(34.dp)) {
                    RoundButton(Icons.Rounded.SkipPrevious, 76.dp) { pm.previous() }
                    BigPlay(s.isPlaying, s.isLoading) { pm.togglePlay() }
                    RoundButton(Icons.Rounded.SkipNext, 76.dp) { pm.next() }
                }
                Spacer(Modifier.height(28.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton(
                        if (isFav) "U favoritima" else "Favorit",
                        if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    ) { state.c.store.toggleFavorite(t) }
                    PillButton("Playlista", Icons.AutoMirrored.Rounded.PlaylistAdd) { state.trackDialog = t }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    t.artists.firstOrNull()?.let { a ->
                        PillButton("Izvođač", Icons.Rounded.Person) { state.open(Screen.Artist(a.browseId, a.name)) }
                    }
                    PillButton("Slične pjesme", Icons.Rounded.AutoAwesome) {
                        state.toast("Tražim slične pjesme…")
                        scope.launch {
                            val exclude = (pm.queue.value.map { it.track.videoId } + t.videoId).toSet()
                            runCatching { state.c.yt.autoMix(t, exclude, 10) }
                                .onSuccess { state.enqueueAll(it) }
                                .onFailure { state.toast("Slične pjesme se nisu učitale") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KindLabel(kind: TrackKind, auto: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val (text, color) = when (kind) {
            TrackKind.SONG -> "PJESMA" to Color(0xFF34D399)
            TrackKind.VIDEO -> "VIDEO VERZIJA (pjesma nije pronađena)" to Color(0xFFFBBF24)
            TrackKind.UNKNOWN -> "YOUTUBE" to JB.Text2
        }
        Box(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(color.copy(alpha = 0.16f))
                .padding(horizontal = 12.dp, vertical = 5.dp),
        ) { Text(text, style = ts(15.sp, FontWeight.Bold, color)) }
        if (auto) {
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(JB.Accent.copy(alpha = 0.18f))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) { Text("AUTOMATSKI NASTAVAK", style = ts(15.sp, FontWeight.Bold, JB.AccentSoft)) }
        }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, size: Dp, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).background(JB.Button).tap(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.55f)) }
}

@Composable
private fun BigPlay(playing: Boolean, loading: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(104.dp)
            .shadow(26.dp, CircleShape, ambientColor = JB.Purple, spotColor = JB.Purple)
            .clip(CircleShape)
            .background(JB.PlayButton)
            .tap(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (loading && playing) CircularProgressIndicator(color = Color.White, strokeWidth = 4.dp, modifier = Modifier.size(50.dp))
        else Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(60.dp))
    }
}

@Composable
private fun RadioNowPlaying(state: AppState) {
    val pm = state.c.player
    val s by pm.state.collectAsState()
    val radio by state.c.store.radio.collectAsState()
    val st = s.station ?: return
    val isFav = radio.favorites.any { it.uuid == st.uuid }

    Column(Modifier.fillMaxSize()) {
        PageTitle(state, "Sada svira — radio")
        Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Artwork(st.favicon, Modifier.size(420.dp), RoundedCornerShape(22.dp), Icons.Rounded.Radio, fit = true)
            Spacer(Modifier.width(48.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(if (s.isPlaying) Color(0xFFEF4444) else JB.Text3))
                    Spacer(Modifier.width(10.dp))
                    Text(if (s.isPlaying) "UŽIVO" else "ZAUSTAVLJENO", style = ts(17.sp, FontWeight.Bold, JB.Text2))
                }
                Spacer(Modifier.height(14.dp))
                Text(st.name.trim(), style = ts(42.sp, FontWeight.ExtraBold).copy(lineHeight = 48.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                Text(
                    s.radioTitle ?: "Naziv pjesme nije dostupan",
                    style = ts(26.sp, FontWeight.Medium, if (s.radioTitle != null) JB.Text else JB.Text3),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    listOfNotNull(
                        "${flagOf(st.countryCode)} ${countryName(st.countryCode, st.country)}".trim(),
                        st.tags?.split(',')?.filter { it.isNotBlank() }?.take(4)?.joinToString(", "),
                        st.bitrate?.takeIf { it > 0 }?.let { "$it kbps ${st.codec ?: ""}".trim() },
                    ).joinToString("  •  "),
                    style = ts(18.sp, color = JB.Text2),
                    maxLines = 2,
                )
                Spacer(Modifier.height(34.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(34.dp)) {
                    RoundButton(if (s.isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, 104.dp) { pm.togglePlay() }
                    RoundButton(Icons.Rounded.SkipNext, 76.dp) { pm.radioNext() }
                    RoundButton(if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder, 76.dp, if (isFav) JB.Gold else Color.White) {
                        state.c.store.toggleRadioFavorite(st)
                    }
                }
                Spacer(Modifier.height(28.dp))
                val title = s.radioTitle
                if (!title.isNullOrBlank()) {
                    PillButton("Nađi ovu pjesmu na YouTubeu", Icons.Rounded.Search) {
                        state.goRoot(state.root)
                        state.searchMode = SearchMode.MUSIC
                        state.query = title
                        state.open(Screen.Search)
                    }
                }
            }
        }
    }
}
