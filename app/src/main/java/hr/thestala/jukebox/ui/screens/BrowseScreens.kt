package hr.thestala.jukebox.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hr.thestala.jukebox.core.model.AlbumItem
import hr.thestala.jukebox.core.model.ArtistItem
import hr.thestala.jukebox.core.model.BrowsePage
import hr.thestala.jukebox.core.model.PlaylistItem
import hr.thestala.jukebox.data.CuratedGroup
import hr.thestala.jukebox.data.ExYu
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.Genres
import hr.thestala.jukebox.ui.Screen
import hr.thestala.jukebox.ui.components.Chip
import hr.thestala.jukebox.ui.components.Message
import hr.thestala.jukebox.ui.components.PillButton
import hr.thestala.jukebox.ui.components.tap
import hr.thestala.jukebox.ui.UserError
import hr.thestala.jukebox.ui.load
import hr.thestala.jukebox.ui.playAll
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts
import kotlinx.coroutines.launch

// =====================================================================
// ŽANROVI
// =====================================================================
@Composable
fun GenresScreen(state: AppState) {
    LazyColumn(Modifier.fillMaxSize()) {
        item { PageTitle(state, "Žanrovi", "Odaberi žanr — pjesme i playliste s YouTube Musica") }
        item {
            Spacer(Modifier.height(8.dp))
            CardGrid(Genres.all) { g, m -> GenreTile(g, m) { state.open(Screen.Genre(g.key)) } }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun GenreScreen(state: AppState, key: String) {
    val g = Genres.byKey(key) ?: return Message("Nepoznat žanr")
    val repo = state.c.repo
    val page = load("genre", key) { repo.genre(g.key, g.aliases, g.query) }
    val scope = rememberCoroutineScope()

    fun playGenre(shuffle: Boolean) {
        val secs = page.value ?: return
        val tracks = secs.flatMap { it.tracks }
        if (tracks.size >= 5) {
            state.playAll(tracks, shuffle)
            return
        }
        val pl = secs.flatMap { it.items }.filterIsInstance<PlaylistItem>().firstOrNull()
            ?: return state.playAll(tracks, shuffle)
        state.toast("Učitavam \"${pl.title}\"…")
        scope.launch {
            runCatching { repo.playlist(pl.browseId).allTracks }
                .onSuccess { state.playAll(it, shuffle = true) }
                .onFailure { state.toast("Playlista se nije učitala") }
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            PageTitle(state, g.label, "Žanr") {
                PillButton("Pusti žanr", Icons.Rounded.PlayArrow, primary = true) { playGenre(false) }
            }
        }
        for (gk in g.exYu) {
            val grp = ExYu.group(gk) ?: continue
            item(key = "exyu-$gk") { CuratedArtistsBlock(state, grp) }
        }
        loaded(page, empty = { it.isEmpty() }) { sections(state, it) }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// =====================================================================
// IZVOĐAČI
// =====================================================================
@Composable
fun ArtistsScreen(state: AppState) {
    val repo = state.c.repo
    val seen by state.c.store.artistsSeen.collectAsState()
    val recent = seen.values.sortedByDescending { it.lastSeen }.take(COLS * 2)
        .map { ArtistItem(it.browseId, it.name, it.thumbnail) }
    val chartCountry = ExYu.chartSource(state.c.store.settings.collectAsState().value.chartCountry)
    val popular = load("chart-artists", chartCountry) {
        repo.chartArtists().ifEmpty {
            // rezerva: izvođači s top liste
            repo.topHits().second.flatMap { it.artists }
                .filter { it.browseId != null }
                .distinctBy { it.browseId }
                .map { ArtistItem(it.browseId!!, it.name, null, "Izvođač") }
        }
    }
    // izvođači koje najviše slušaš (iz povijesti), s omotom njihove najslušanije pjesme
    val history by state.c.store.history.collectAsState()
    val mine = history.values
        .flatMap { st -> st.track.artists.filter { it.browseId != null }.map { it to st } }
        .groupBy { it.first.browseId!! }
        .map { (id, list) ->
            val top = list.maxBy { it.second.count }
            val plays = list.sumOf { it.second.count }
            ArtistItem(id, top.first.name, seen[id]?.thumbnail ?: top.second.track.thumbnail, "$plays× slušano") to plays
        }
        .sortedByDescending { it.second }
        .map { it.first }
        .take(COLS * 2)
    LazyColumn(Modifier.fillMaxSize()) {
        item { PageTitle(state, "Izvođači", "Za bilo kojeg izvođača upotrijebi tražilicu gore") }
        if (mine.isNotEmpty()) {
            item {
                Text("Najviše slušaš", style = ts(27.sp, FontWeight.Bold), modifier = Modifier.padding(top = 8.dp, bottom = 12.dp))
                CardGrid(mine) { a, m -> ItemCard(state, a, m) }
            }
        }
        if (recent.isNotEmpty()) {
            item {
                Text("Nedavno otvoreni", style = ts(27.sp, FontWeight.Bold), modifier = Modifier.padding(top = 22.dp, bottom = 12.dp))
                CardGrid(recent) { a, m -> ItemCard(state, a, m) }
            }
        }
        for (g in ExYu.groups) {
            item(key = "exyu-${g.key}") { CuratedArtistsBlock(state, g) }
        }
        item {
            Text("Trenutno popularno u regiji", style = ts(27.sp, FontWeight.Bold), modifier = Modifier.padding(top = 22.dp))
            Text(
                "YouTube ljestvica za Srbiju — za Hrvatsku YouTube nema ljestvicu",
                style = ts(16.sp, FontWeight.Medium, JB.Text2),
                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
            )
        }
        item {
            Loaded(popular, empty = { it.isEmpty() }) { list -> CardGrid(list.take(COLS * 4)) { a, m -> ItemCard(state, a, m) } }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Skupina izvođača domaće scene (vidi data/ExYu); slike se dohvaćaju jednom i pamte. */
@Composable
fun CuratedArtistsBlock(state: AppState, g: CuratedGroup) {
    val images by state.c.store.artistImages.collectAsState()
    LaunchedEffect(g.key) { state.c.repo.resolveArtistImages(g.artists) }
    Text(g.title, style = ts(27.sp, FontWeight.Bold), modifier = Modifier.padding(top = 22.dp, bottom = 12.dp))
    CardGrid(g.artists.map { ArtistItem(it.browseId, it.name, images[it.browseId]) }) { a, m -> ItemCard(state, a, m) }
}

@Composable
fun ArtistScreen(state: AppState, browseId: String?, name: String) {
    val repo = state.c.repo
    val page = load("artist", browseId, name) {
        val id = browseId ?: repo.artistByName(name)?.browseId ?: throw UserError("Izvođač \"$name\" nije pronađen.")
        id to repo.artist(id)
    }
    val scope = rememberCoroutineScope()

    fun playArtist(shuffle: Boolean) {
        val (id, p) = page.value ?: return
        state.toast("Učitavam pjesme…")
        scope.launch {
            runCatching { repo.artistSongs(id) }
                .map { it.ifEmpty { p.allTracks } }
                .onSuccess { state.playAll(it, shuffle) }
                .onFailure { state.playAll(p.allTracks, shuffle) }
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        val header = page.value?.second?.header
        item {
            PageTitle(state, header?.title ?: name, header?.subtitle ?: "Izvođač")
        }
        if (page.value != null) {
            item {
                DetailHeader(
                    image = header?.thumbnail,
                    circle = true,
                    title = header?.title ?: name,
                    subtitle = header?.subtitle,
                    description = header?.description,
                ) {
                    PillButton("Pusti sve", Icons.Rounded.PlayArrow, primary = true) { playArtist(false) }
                    PillButton("Promiješaj", Icons.Rounded.Shuffle) { playArtist(true) }
                }
            }
        }
        loaded(page, empty = { it.second.sections.isEmpty() }, emptyText = "Izvođač nije pronađen.") { (_, p) ->
            sections(state, p.sections, maxTracks = 10)
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// =====================================================================
// ALBUMI
// =====================================================================
@Composable
fun AlbumsScreen(state: AppState) {
    val repo = state.c.repo
    val recent by state.c.store.recentAlbums.collectAsState()
    val fresh = load("new-albums") { repo.newReleases() }
    LazyColumn(Modifier.fillMaxSize()) {
        item { PageTitle(state, "Albumi", "Novi albumi i albumi koje si nedavno otvorio") }
        if (recent.isNotEmpty()) {
            item {
                Text("Nedavno otvoreni", style = ts(27.sp, FontWeight.Bold), modifier = Modifier.padding(top = 8.dp, bottom = 12.dp))
                CardGrid(recent.take(COLS * 2)) { a, m -> ItemCard(state, a, m) }
            }
        }
        item { Text("Novi albumi", style = ts(27.sp, FontWeight.Bold), modifier = Modifier.padding(top = 22.dp, bottom = 12.dp)) }
        item {
            Loaded(fresh, empty = { it.isEmpty() }) { list -> CardGrid(list.take(COLS * 4)) { a, m -> ItemCard(state, a, m) } }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Album ili YouTube playlista: zaglavlje + popis pjesama. */
@Composable
fun CollectionScreen(state: AppState, browseId: String, title: String, isAlbum: Boolean) {
    val repo = state.c.repo
    val page = load("collection", browseId) { if (isAlbum) repo.album(browseId) else repo.playlist(browseId) }
    val p: BrowsePage? = page.value

    if (isAlbum && p?.header != null) {
        LaunchedEffect(browseId) {
            val h = p.header ?: return@LaunchedEffect
            state.c.store.rememberAlbum(AlbumItem(browseId, h.title, h.artists, null, h.thumbnail, h.subtitle))
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item { PageTitle(state, p?.header?.title ?: title, if (isAlbum) "Album" else "Playlista") }
        loaded(page, empty = { it.allTracks.isEmpty() }, emptyText = "Nema pjesama.") { pg ->
            val tracks = pg.allTracks
            item {
                DetailHeader(
                    image = pg.header?.thumbnail ?: tracks.firstOrNull()?.thumbnail,
                    title = pg.header?.title ?: title,
                    subtitle = listOfNotNull(
                        pg.header?.artists?.joinToString(", ") { it.name }?.ifBlank { null },
                        pg.header?.subtitle,
                        "${tracks.size} pjesama",
                    ).joinToString("  •  "),
                    description = pg.header?.description,
                    onSubtitle = pg.header?.artists?.firstOrNull()?.let { a -> { state.open(Screen.Artist(a.browseId, a.name)) } },
                ) {
                    PlayButtons(state, { tracks })
                    if (!isAlbum) {
                        PillButton("Spremi", Icons.AutoMirrored.Rounded.PlaylistAdd) {
                            state.c.store.savePlaylist(pg.header?.title ?: title, tracks)
                            state.toast("Spremljeno u Moje playliste")
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            items(tracks.size, key = { "c$it" }) { i -> SongRow(state, tracks[i], index = i + 1) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// =====================================================================
// TOP HITOVI
// =====================================================================
@Composable
fun TopHitsScreen(state: AppState) {
    val repo = state.c.repo
    val settings by state.c.store.settings.collectAsState()
    val top = load("tophits", ExYu.chartSource(settings.chartCountry)) { repo.topHits() }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            PageTitle(state, "Top hitovi", top.value?.first) {
                PlayButtons(state, { top.value?.second.orEmpty() })
            }
        }
        item {
            Row(Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((code, label) in ExYu.CHART_CHOICES) {
                    Chip(label, ExYu.isChartSelected(settings.chartCountry, code)) {
                        state.c.store.updateSettings { it.copy(chartCountry = code) }
                    }
                }
            }
        }
        loaded(top, empty = { it.second.isEmpty() }, emptyText = "Top lista trenutno nije dostupna.") { (_, tracks) ->
            items(tracks.size, key = { "th$it" }) { i -> SongRow(state, tracks[i], index = i + 1) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// =====================================================================
// zaglavlje detalja (album, playlista, izvođač)
// =====================================================================
@Composable
fun DetailHeader(
    image: String?,
    title: String,
    subtitle: String?,
    description: String? = null,
    circle: Boolean = false,
    onSubtitle: (() -> Unit)? = null,
    buttons: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        BigArtwork(image, 190.dp, circle)
        Spacer(Modifier.width(30.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = ts(36.sp, FontWeight.ExtraBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    subtitle,
                    style = ts(19.sp, FontWeight.Medium, if (onSubtitle != null) JB.Link else JB.Text2),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (onSubtitle != null) Modifier.tap(onClick = onSubtitle) else Modifier,
                )
            }
            if (!description.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(description, style = ts(16.sp, color = JB.Text3), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { buttons() }
        }
    }
}
