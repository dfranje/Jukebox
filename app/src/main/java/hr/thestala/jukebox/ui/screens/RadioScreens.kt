package hr.thestala.jukebox.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Nightlife
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Whatshot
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hr.thestala.jukebox.core.model.Country
import hr.thestala.jukebox.core.model.Station
import hr.thestala.jukebox.player.PlaybackManager
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.RadioCategory
import hr.thestala.jukebox.ui.Screen
import hr.thestala.jukebox.ui.components.Artwork
import hr.thestala.jukebox.ui.components.EqBars
import hr.thestala.jukebox.ui.components.PillButton
import hr.thestala.jukebox.ui.components.tap
import hr.thestala.jukebox.ui.load
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts
import java.util.Locale

val RADIO_CATEGORIES = listOf(
    RadioCategory("country:HR", "Hrvatska", Icons.Rounded.Flag, listOf(Color(0xFFE11D48), Color(0xFF1E3A8A))),
    RadioCategory("top", "Najbolje ocijenjene", Icons.Rounded.Star, listOf(Color(0xFFF59E0B), Color(0xFF7C2D12))),
    RadioCategory("popular", "Najslušanije", Icons.AutoMirrored.Rounded.TrendingUp, listOf(Color(0xFF8B5CF6), Color(0xFF312E81))),
    RadioCategory("tag:pop", "Pop", Icons.Rounded.MusicNote, listOf(Color(0xFFDB2777), Color(0xFF4C1D95))),
    RadioCategory("tag:rock", "Rock", Icons.Rounded.Whatshot, listOf(Color(0xFFDC2626), Color(0xFF450A0A))),
    RadioCategory("tag:dance", "Dance", Icons.Rounded.Nightlife, listOf(Color(0xFF2563EB), Color(0xFF581C87))),
    RadioCategory("tag:folk", "Narodna", Icons.Rounded.Celebration, listOf(Color(0xFFEA580C), Color(0xFF7C2D12))),
    RadioCategory("tag:jazz", "Jazz", Icons.Rounded.Piano, listOf(Color(0xFFCA8A04), Color(0xFF422006))),
    RadioCategory("tag:80s", "80-e", Icons.Rounded.Album, listOf(Color(0xFFEC4899), Color(0xFF3730A3))),
    RadioCategory("tag:90s", "90-e", Icons.Rounded.Radio, listOf(Color(0xFF14B8A6), Color(0xFF312E81))),
    RadioCategory("tag:chillout", "Chill", Icons.Rounded.SelfImprovement, listOf(Color(0xFF06B6D4), Color(0xFF1E1B4B))),
    RadioCategory("tag:electronic", "Elektronika", Icons.Rounded.Headphones, listOf(Color(0xFF0EA5E9), Color(0xFF0C4A6E))),
    RadioCategory("tag:hip-hop", "Hip-Hop", Icons.Rounded.Mic, listOf(Color(0xFFF97316), Color(0xFF431407))),
    RadioCategory("tag:classical", "Klasika", Icons.Rounded.Piano, listOf(Color(0xFF94A3B8), Color(0xFF1E293B))),
    RadioCategory("tag:news", "Vijesti", Icons.Rounded.Newspaper, listOf(Color(0xFF64748B), Color(0xFF0F172A))),
    RadioCategory("tag:sport", "Sport", Icons.Rounded.SportsSoccer, listOf(Color(0xFF16A34A), Color(0xFF052E16))),
)

/** Zastava iz dvoslovne oznake države (emoji). */
fun flagOf(code: String?): String {
    val c = code?.uppercase()?.takeIf { it.length == 2 && it.all { ch -> ch in 'A'..'Z' } } ?: return "🌐"
    return String(Character.toChars(0x1F1E6 + (c[0] - 'A'))) + String(Character.toChars(0x1F1E6 + (c[1] - 'A')))
}

private val HR = Locale("hr")

fun countryName(code: String?, fallback: String? = null): String {
    if (code.isNullOrBlank()) return fallback ?: ""
    val n = Locale("", code.uppercase()).getDisplayCountry(HR)
    return if (n.isBlank() || n.equals(code, ignoreCase = true)) fallback ?: code else n
}

/** Svaki redak mreže je zasebna stavka liste (za duge popise stanica). */
fun <T> LazyListScope.gridItems(list: List<T>, keyPrefix: String, cols: Int = COLS, card: @Composable (T, Modifier) -> Unit) {
    val rows = list.chunked(cols)
    items(rows.size, key = { "$keyPrefix$it" }) { r ->
        Row(Modifier.padding(bottom = GAP), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            for (it in rows[r]) card(it, Modifier.weight(1f))
            repeat(cols - rows[r].size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

// =====================================================================
// RADIO
// =====================================================================
@Composable
fun RadioScreen(state: AppState) {
    val radio by state.c.store.radio.collectAsState()
    val ps by state.c.player.state.collectAsState()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            PageTitle(state, "Radio", "Stanice uživo iz cijelog svijeta — za određenu stanicu upotrijebi tražilicu gore") {
                if (ps.source == PlaybackManager.Source.RADIO && ps.isPlaying) {
                    PillButton("Zaustavi radio", Icons.Rounded.Stop, danger = true) { state.c.player.stopRadio() }
                }
                PillButton("Po državama", Icons.Rounded.Language) { state.open(Screen.RadioCountries) }
            }
        }
        if (radio.favorites.isNotEmpty()) {
            item { RadioHeading("Omiljene stanice") }
            gridItems(radio.favorites, "fav") { st, m -> StationCard(state, st, radio.favorites, m) }
        }
        item { RadioHeading("Kategorije") }
        gridItems(RADIO_CATEGORIES, "cat", cols = 8) { cat, m -> CategoryTile(cat, m) { state.open(Screen.RadioList(cat.key, cat.label)) } }
        if (radio.recent.isNotEmpty()) {
            val recent = radio.recent.take(COLS * 2)
            item { RadioHeading("Nedavno slušane") }
            gridItems(recent, "rec") { st, m -> StationCard(state, st, recent, m) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun RadioHeading(text: String) {
    Text(text, style = ts(27.sp, FontWeight.Bold), modifier = Modifier.padding(top = 10.dp, bottom = 12.dp))
}

@Composable
fun RadioListScreen(state: AppState, key: String, title: String) {
    val list = load("radio", key) { state.c.repo.stations(key) }
    LazyColumn(Modifier.fillMaxSize()) {
        item { PageTitle(state, title, list.value?.let { "${it.size} stanica" } ?: "Radio") }
        loaded(list, empty = { it.isEmpty() }, emptyText = "Nema stanica.") { stations ->
            gridItems(stations, "st") { st, m -> StationCard(state, st, stations, m) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun RadioCountriesScreen(state: AppState) {
    val list = load("countries") { state.c.repo.countries() }
    val first = listOf("HR", "BA", "RS", "SI", "ME", "MK", "AT", "DE", "IT", "GB", "US")
    LazyColumn(Modifier.fillMaxSize()) {
        item { PageTitle(state, "Radio po državama") }
        loaded(list, empty = { it.isEmpty() }) { countries ->
            val sorted = countries.filter { it.stationCount > 0 && it.code.length == 2 }
                .sortedWith(compareBy<Country> { first.indexOf(it.code.uppercase()).let { i -> if (i < 0) 999 else i } }.thenByDescending { it.stationCount })
            gridItems(sorted, "c", cols = 5) { c, m ->
                CountryTile(c, m) { state.open(Screen.RadioList("country:${c.code.uppercase()}", countryName(c.code, c.name))) }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// =====================================================================
// kartice
// =====================================================================
@Composable
fun StationCard(state: AppState, st: Station, context: List<Station>, modifier: Modifier = Modifier) {
    val ps by state.c.player.state.collectAsState()
    val radio by state.c.store.radio.collectAsState()
    val isFav = radio.favorites.any { it.uuid == st.uuid }
    val playing = ps.source == PlaybackManager.Source.RADIO && ps.station?.uuid == st.uuid
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .clip(shape)
            .then(if (playing) Modifier.background(JB.Highlight) else Modifier.background(JB.PanelDark))
            .border(1.dp, if (playing) JB.Accent else JB.Line.copy(alpha = 0.6f), shape)
            .tap {
                if (playing && ps.isPlaying) state.open(Screen.NowPlaying)
                else state.c.player.playStation(st, context)
            },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.3f)) {
            Artwork(st.favicon, Modifier.fillMaxSize(), RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp), Icons.Rounded.Radio, fit = true)
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Color(0x99000000))
                    .tap { state.c.store.toggleRadioFavorite(st) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder, null, tint = if (isFav) JB.Gold else Color.White, modifier = Modifier.size(26.dp))
            }
            if (playing) {
                EqBars(ps.isPlaying, Modifier.align(Alignment.BottomStart).padding(8.dp))
            }
        }
        Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
            Text(st.name.trim(), style = ts(17.sp, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    flagOf(st.countryCode) + " " + (st.countryCode ?: ""),
                    st.tags?.split(',')?.firstOrNull { it.isNotBlank() }?.trim(),
                    st.bitrate?.takeIf { it > 0 }?.let { "$it kbps" },
                ).joinToString(" • "),
                style = ts(14.sp, color = JB.Text2),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CategoryTile(cat: RadioCategory, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(112.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(cat.colors))
            .tap(onClick = onClick),
    ) {
        Icon(cat.icon, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp).size(42.dp))
        Text(
            cat.label,
            style = ts(16.sp, FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 12.dp, start = 6.dp, end = 6.dp),
        )
    }
}

@Composable
private fun CountryTile(c: Country, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .height(78.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(JB.PanelDark)
            .border(1.dp, JB.Line.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .tap(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(flagOf(c.code), style = ts(32.sp))
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(countryName(c.code, c.name), style = ts(18.sp, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${c.stationCount} stanica", style = ts(14.sp, color = JB.Text2), maxLines = 1)
        }
    }
}
