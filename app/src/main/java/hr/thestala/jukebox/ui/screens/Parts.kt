package hr.thestala.jukebox.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hr.thestala.jukebox.core.model.AlbumItem
import hr.thestala.jukebox.core.model.ArtistItem
import hr.thestala.jukebox.core.model.MusicItem
import hr.thestala.jukebox.core.model.PlaylistItem
import hr.thestala.jukebox.core.model.Section
import hr.thestala.jukebox.core.model.Track
import hr.thestala.jukebox.player.PlaybackManager
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.GenreDef
import hr.thestala.jukebox.ui.Load
import hr.thestala.jukebox.ui.Loader
import hr.thestala.jukebox.ui.Screen
import hr.thestala.jukebox.ui.components.Artwork
import hr.thestala.jukebox.ui.components.EqBars
import hr.thestala.jukebox.ui.components.Loading
import hr.thestala.jukebox.ui.components.MediaCard
import hr.thestala.jukebox.ui.components.Message
import hr.thestala.jukebox.ui.components.PillButton
import hr.thestala.jukebox.ui.components.ResImage
import hr.thestala.jukebox.ui.components.SectionHeader
import hr.thestala.jukebox.ui.components.TrackRow
import hr.thestala.jukebox.ui.components.tap
import hr.thestala.jukebox.ui.enqueueAll
import hr.thestala.jukebox.ui.playAll
import hr.thestala.jukebox.ui.tapTrack
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts

/** Razmak između kartica (kao na dizajnu: 6 kartica u širini sadržaja). */
val GAP = 17.dp
const val COLS = 6

// ---------------------------------------------------------------- zaglavlje stranice
@Composable
fun PageTitle(
    state: AppState,
    title: String,
    subtitle: String? = null,
    showBack: Boolean = state.stack.size > 1,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(Modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
        if (showBack) {
            Box(
                Modifier.size(58.dp).clip(CircleShape).background(JB.Button).tap { state.back() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = JB.Text, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.width(18.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = ts(32.sp, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = ts(17.sp, color = JB.Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** Gumbi "Pusti sve / Promiješaj / Dodaj u red" za popis pjesama. */
@Composable
fun PlayButtons(state: AppState, tracks: () -> List<Track>, queueButton: Boolean = true) {
    PillButton("Pusti sve", Icons.Rounded.PlayArrow, primary = true) { state.playAll(tracks()) }
    PillButton("Promiješaj", Icons.Rounded.Shuffle) { state.playAll(tracks(), shuffle = true) }
    if (queueButton) PillButton("U red", Icons.AutoMirrored.Rounded.QueueMusic) { state.enqueueAll(tracks()) }
}

// ---------------------------------------------------------------- redak pjesme s izbornikom
@Composable
fun SongRow(
    state: AppState,
    track: Track,
    index: Int? = null,
    modifier: Modifier = Modifier,
    extra: (@Composable () -> Unit)? = null,
) {
    val ps by state.c.player.state.collectAsState()
    val playing = ps.source == PlaybackManager.Source.YOUTUBE && ps.current?.track?.videoId == track.videoId
    TrackRow(
        track = track,
        modifier = modifier,
        index = index,
        highlighted = playing,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (playing) EqBars(ps.isPlaying, Modifier.padding(end = 6.dp))
                extra?.invoke()
                Box(
                    Modifier.size(52.dp).clip(CircleShape).tap { state.trackDialog = track },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.MoreVert, null, tint = JB.Text2, modifier = Modifier.size(28.dp))
                }
            }
        },
    ) { state.tapTrack(track) }
}

// ---------------------------------------------------------------- kartice
@Composable
fun ItemCard(state: AppState, item: MusicItem, modifier: Modifier = Modifier, width: Dp? = null) {
    when (item) {
        is Track -> MediaCard(item.title, item.artistText, item.thumbnail, modifier, width = width) { state.tapTrack(item) }
        is AlbumItem -> MediaCard(
            item.title,
            listOfNotNull(item.artistText.ifBlank { null }, item.year).joinToString(" • ").ifBlank { item.subtitle },
            item.thumbnail,
            modifier,
            width = width,
        ) { state.open(Screen.Album(item.browseId, item.title)) }
        is PlaylistItem -> MediaCard(item.title, item.subtitle, item.thumbnail, modifier, width = width, icon = Icons.AutoMirrored.Rounded.QueueMusic) {
            state.open(Screen.YtPlaylist(item.browseId, item.title))
        }
        is ArtistItem -> MediaCard(
            item.title,
            item.subtitle ?: "Izvođač",
            item.thumbnail,
            modifier,
            width = width,
            imageHeight = 150.dp,
            circle = true,
            icon = Icons.Rounded.Person,
        ) { state.open(Screen.Artist(item.browseId, item.title)) }
    }
}

/** Mreža kartica: 6 u retku, zadnji redak se popunjava praznim mjestima. */
@Composable
fun <T> CardGrid(items: List<T>, cols: Int = COLS, card: @Composable (T, Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
        for (row in items.chunked(cols)) {
            Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                for (it in row) card(it, Modifier.weight(1f))
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Vodoravni niz kartica (za sekcije s albumima / playlistama / izvođačima). */
@Composable
fun CardRow(state: AppState, items: List<MusicItem>) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(GAP), contentPadding = PaddingValues(end = 10.dp)) {
        itemsIndexed(items, key = { i, it -> "$i" + keyOf(it) }) { _, it -> ItemCard(state, it, width = 165.dp) }
    }
}

fun keyOf(it: MusicItem): String = when (it) {
    is Track -> "t" + it.videoId
    is AlbumItem -> "a" + it.browseId
    is PlaylistItem -> "p" + it.browseId
    is ArtistItem -> "r" + it.browseId
}

/** Sekcije s YouTube Musica (stranica izvođača, žanra …) kao stavke LazyColumna. */
fun LazyListScope.sections(state: AppState, sections: List<Section>, maxTracks: Int = 10) {
    sections.forEachIndexed { si, sec ->
        val tracks = sec.tracks
        val others = sec.items.filterNot { it is Track }
        if (tracks.isNotEmpty() && tracks.size >= others.size) {
            item(key = "sh$si") {
                Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(sec.title.ifBlank { "Pjesme" }, style = ts(27.sp, FontWeight.Bold), modifier = Modifier.weight(1f))
                    PillButton("Pusti", Icons.Rounded.PlayArrow, height = 46.dp) { state.playAll(tracks) }
                }
            }
            val shown = tracks.take(maxTracks)
            items(shown.size, key = { "s$si-$it-${shown[it].videoId}" }) { i -> SongRow(state, shown[i]) }
        } else if (sec.items.isNotEmpty()) {
            item(key = "sh$si") {
                Text(
                    sec.title.ifBlank { "Preporuke" },
                    style = ts(27.sp, FontWeight.Bold),
                    modifier = Modifier.padding(top = 18.dp, bottom = 12.dp),
                )
            }
            item(key = "sr$si") { CardRow(state, sec.items) }
        }
    }
}

/** Prikaz stanja učitavanja; sadržaj se crta tek kad su podaci stigli. */
@Composable
fun <T> Loaded(loader: Loader<T>, empty: (T) -> Boolean = { false }, emptyText: String = "Ništa nije pronađeno.", content: @Composable (T) -> Unit) {
    when (val s = loader.state) {
        is Load.Loading -> Loading()
        is Load.Err -> Message(s.message, retry = loader.retry)
        is Load.Ok -> if (empty(s.value)) Message(emptyText, retry = loader.retry) else content(s.value)
    }
}

fun <T> LazyListScope.loaded(loader: Loader<T>, empty: (T) -> Boolean = { false }, emptyText: String = "Ništa nije pronađeno.", content: LazyListScope.(T) -> Unit) {
    when (val s = loader.state) {
        is Load.Loading -> item { Loading() }
        is Load.Err -> item { Message(s.message, retry = loader.retry) }
        is Load.Ok -> if (empty(s.value)) item { Message(emptyText, retry = loader.retry) } else content(s.value)
    }
}

// ---------------------------------------------------------------- pločica žanra
@Composable
fun GenreTile(g: GenreDef, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(modifier.aspectRatio(165f / 152f).clip(shape).tap(onClick = onClick)) {
        if (g.image != null) {
            // slika s dizajna već sadrži naziv žanra
            ResImage(g.image, Modifier.fillMaxSize(), androidx.compose.ui.layout.ContentScale.FillBounds)
        } else {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(g.colors)))
            g.icon?.let {
                Icon(it, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.align(Alignment.Center).padding(bottom = 30.dp).size(64.dp))
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000)))),
            )
            Text(
                g.label,
                style = ts(22.sp, FontWeight.SemiBold),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            )
        }
    }
}

@Composable
fun BigArtwork(url: String?, size: Dp, circle: Boolean = false) {
    Artwork(url, Modifier.size(size), if (circle) CircleShape else RoundedCornerShape(16.dp))
}
