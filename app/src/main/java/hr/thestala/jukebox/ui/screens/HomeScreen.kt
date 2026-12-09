package hr.thestala.jukebox.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hr.thestala.jukebox.R
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.Genres
import hr.thestala.jukebox.ui.Screen
import hr.thestala.jukebox.ui.components.MediaCard
import hr.thestala.jukebox.ui.components.ResImage
import hr.thestala.jukebox.ui.components.SectionHeader
import hr.thestala.jukebox.ui.components.tap
import hr.thestala.jukebox.ui.load
import hr.thestala.jukebox.ui.playAll
import hr.thestala.jukebox.ui.tapTrack
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(state: AppState) {
    val repo = state.c.repo
    val chart = hr.thestala.jukebox.data.ExYu.chartSource(state.c.store.settings.collectAsState().value.chartCountry)
    val top = load("home-top", chart) { repo.topHits() }
    val history by state.c.store.history.collectAsState()
    val radio by state.c.store.radio.collectAsState()
    val recent = history.values.sortedByDescending { it.lastPlayed }.map { it.track }.take(COLS)

    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "hero") { Hero(state) { top.value?.second } }

        item(key = "genres-h") {
            Spacer(Modifier.height(20.dp))
            SectionHeader("Popularni žanrovi", "Prikaži sve") { state.goRoot(Screen.Genres) }
            Spacer(Modifier.height(6.dp))
        }
        item(key = "genres") {
            Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                for (g in Genres.all.take(COLS)) {
                    GenreTile(g, Modifier.weight(1f)) { state.open(Screen.Genre(g.key)) }
                }
            }
        }

        item(key = "top-h") {
            Spacer(Modifier.height(17.dp))
            SectionHeader("Top hitovi", "Prikaži sve") { state.goRoot(Screen.TopHits) }
            Spacer(Modifier.height(6.dp))
        }
        item(key = "top") {
            Loaded(top, empty = { it.second.isEmpty() }, emptyText = "Top lista trenutno nije dostupna.") { (_, tracks) ->
                CardGrid(tracks.take(COLS)) { t, m -> MediaCard(t.title, t.artistText, t.thumbnail, m, width = null) { state.tapTrack(t) } }
            }
        }

        if (recent.isNotEmpty()) {
            item(key = "recent-h") {
                Spacer(Modifier.height(26.dp))
                SectionHeader("Nedavno slušano", "Pusti sve") { state.playAll(recent) }
                Spacer(Modifier.height(6.dp))
            }
            item(key = "recent") {
                CardGrid(recent) { t, m -> MediaCard(t.title, t.artistText, t.thumbnail, m, width = null) { state.tapTrack(t) } }
            }
        }

        val stations = radio.favorites.ifEmpty { radio.recent }.take(COLS)
        if (stations.isNotEmpty()) {
            item(key = "radio-h") {
                Spacer(Modifier.height(26.dp))
                SectionHeader(if (radio.favorites.isNotEmpty()) "Omiljene radio stanice" else "Nedavno slušani radio", "Radio") {
                    state.goRoot(Screen.Radio)
                }
                Spacer(Modifier.height(6.dp))
            }
            item(key = "radio") {
                CardGrid(stations) { st, m -> StationCard(state, st, stations, m) }
            }
        }

        item(key = "albums-h") {
            Spacer(Modifier.height(26.dp))
            SectionHeader("Novi albumi", "Prikaži sve") { state.goRoot(Screen.Albums) }
            Spacer(Modifier.height(6.dp))
        }
        item(key = "albums") {
            val albums = load("home-albums") { repo.newReleases() }
            Loaded(albums, empty = { it.isEmpty() }) { list ->
                CardGrid(list.take(COLS)) { a, m -> ItemCard(state, a, m) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Veliki natpis s dizajna; dodir pušta glazbu. */
@Composable
private fun Hero(state: AppState, topHits: () -> List<hr.thestala.jukebox.core.model.Track>?) {
    val pm = state.c.player
    val s by pm.state.collectAsState()
    val queue by pm.queue.collectAsState()
    val scope = rememberCoroutineScope()

    val action: () -> Unit = {
        when {
            s.isPlaying -> state.open(Screen.NowPlaying)
            s.current != null || s.station != null || queue.isNotEmpty() -> pm.togglePlay()
            else -> {
                val list = topHits()
                if (!list.isNullOrEmpty()) state.playAll(list, shuffle = true)
                else scope.launch {
                    runCatching { state.c.repo.topHits().second }
                        .onSuccess { state.playAll(it, shuffle = true) }
                        .onFailure { state.toast("Nema veze s internetom") }
                }
            }
        }
    }

    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(194.dp)
            .clip(shape)
            .border(1.dp, Color(0x55A78BFA), shape)
            .tap(onClick = action),
    ) {
        ResImage(R.drawable.hero_crowd, Modifier.fillMaxSize())
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.62f)
                .background(Brush.horizontalGradient(listOf(Color(0xE60B0A1C), Color(0x990B0A1C), Color.Transparent))),
        )
        Column(Modifier.align(Alignment.CenterStart).padding(start = 60.dp)) {
            val headline = ts(46.sp, FontWeight.ExtraBold, italic = true).copy(
                brush = Brush.verticalGradient(listOf(Color(0xFFDCD6FF), Color(0xFFB9B0F5))),
                lineHeight = 48.sp,
            )
            Text("DOBRA GLAZBA.", style = headline)
            Text("JOŠ BOLJI ŠTIMUNG.", style = headline)
            Spacer(Modifier.height(10.dp))
            Text(
                when {
                    s.isPlaying -> "Svira: ${s.current?.track?.title ?: s.station?.name ?: ""}"
                    s.current != null || s.station != null -> "Dodirni za nastavak!"
                    else -> "Dodirni i kreni s glazbom!"
                },
                style = ts(24.sp, FontWeight.Medium, Color(0xFFEDEBFA)),
                maxLines = 1,
            )
        }
        // gumb s prstenom (na dizajnu desno, središte na x≈979)
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = 929.dp)
                .size(100.dp)
                .shadow(24.dp, CircleShape, ambientColor = JB.Cyan, spotColor = JB.Purple)
                .clip(CircleShape)
                .background(JB.HeroRing)
                .padding(5.dp)
                .clip(CircleShape)
                .background(Color(0xCC17143A))
                .tap { if (s.isPlaying) pm.togglePlay() else action() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (s.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                null,
                tint = Color.White,
                modifier = Modifier.size(56.dp),
            )
        }
    }
}
