package hr.thestala.jukebox.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hr.thestala.jukebox.R
import hr.thestala.jukebox.player.PlaybackManager
import hr.thestala.jukebox.system.BtAmp
import hr.thestala.jukebox.ui.screens.btColor
import hr.thestala.jukebox.ui.screens.btIcon
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.ConfirmRequest
import hr.thestala.jukebox.ui.Screen
import hr.thestala.jukebox.ui.SearchMode
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts
import kotlinx.coroutines.delay
import java.util.Calendar

// =====================================================================
// GORNJA TRAKA: logo, tražilica, sat, postavke
// =====================================================================
@Composable
fun TopBar(state: AppState) {
    Row(Modifier.fillMaxWidth().height(125.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(20.dp))
        Image(
            painterResource(R.drawable.logo_icon),
            contentDescription = null,
            modifier = Modifier.size(172.dp, 94.dp).tap { state.goRoot(Screen.Home) },
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.width(18.dp))
        Column(Modifier.width(238.dp)) {
            Text("JUKEBOX", style = ts(36.sp, FontWeight.ExtraBold), maxLines = 1)
            Text("Odaberi. Pusti. Uživaj.", style = ts(19.sp, color = Color(0xFFD5D2E8)), maxLines = 1)
        }
        SearchPill(state, Modifier.width(847.dp).height(72.dp))
        Spacer(Modifier.weight(1f))
        BtIndicator(state)
        Clock(state)
        Spacer(Modifier.width(26.dp))
        Box(Modifier.width(1.dp).height(58.dp).background(JB.Line))
        Spacer(Modifier.width(24.dp))
        Box(
            Modifier
                .size(74.dp)
                .clip(CircleShape)
                .background(JB.Field)
                .tap { state.goRoot(Screen.Settings) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Settings, null, tint = JB.Text, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.width(16.dp))
    }
}

/** Stanje Bluetooth pojačala u gornjoj traci (samo kad je pojačalo odabrano). */
@Composable
private fun BtIndicator(state: AppState) {
    val st by state.c.bt.status.collectAsState()
    if (!st.available || st.link == BtAmp.Link.NOT_SET) return
    Box(
        Modifier
            .size(60.dp)
            .clip(CircleShape)
            .background(btColor(st.link).copy(alpha = 0.14f))
            .tap { state.open(Screen.Bluetooth) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(btIcon(st.link), null, tint = btColor(st.link), modifier = Modifier.size(32.dp))
    }
    Spacer(Modifier.width(22.dp))
}

@Composable
private fun SearchPill(state: AppState, modifier: Modifier) {
    val active = state.current == Screen.Search
    val shape = RoundedCornerShape(36.dp)
    Row(
        modifier
            .clip(shape)
            .background(JB.Field)
            .border(1.dp, if (state.keyboardVisible) JB.Accent.copy(alpha = 0.8f) else JB.ButtonBorder, shape)
            .tap { state.startSearch() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(37.dp))
        Icon(Icons.Rounded.Search, null, tint = JB.Text, modifier = Modifier.size(34.dp))
        Spacer(Modifier.width(18.dp))
        Box(Modifier.width(1.dp).height(40.dp).background(JB.Line))
        Spacer(Modifier.width(18.dp))
        val radio = state.searchMode == SearchMode.RADIO && active || (!active && state.root == Screen.Radio)
        val placeholder = if (radio) "Pretraži radio stanice…" else "Traži pjesme, izvođače ili albume…"
        if (active && state.query.isNotEmpty()) {
            Text(state.query, style = ts(22.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (state.keyboardVisible) Cursor()
            Box(
                Modifier.size(56.dp).clip(CircleShape).tap { state.query = "" },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Close, null, tint = JB.Text2, modifier = Modifier.size(28.dp)) }
            Spacer(Modifier.width(10.dp))
        } else {
            if (active && state.keyboardVisible) Cursor()
            Text(placeholder, style = ts(22.sp, color = Color(0xFF8E90A8)), maxLines = 1, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun Cursor() {
    var on by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { while (true) { delay(530); on = !on } }
    Box(Modifier.padding(horizontal = 2.dp).width(2.dp).height(30.dp).background(if (on) JB.AccentSoft else Color.Transparent))
}

private val DAYS = listOf("Ned", "Pon", "Uto", "Sri", "Čet", "Pet", "Sub")
private val MONTHS = listOf("sij", "velj", "ožu", "tra", "svi", "lip", "srp", "kol", "ruj", "lis", "stu", "pro")

@Composable
private fun Clock(state: AppState) {
    var now by remember { mutableStateOf(Calendar.getInstance()) }
    val sleep by state.c.player.sleep.collectAsState()
    LaunchedEffect(sleep) {
        while (true) {
            now = Calendar.getInstance()
            // dok odbrojava kraj večeri, osvježavaj češće
            delay(if (sleep.at > 0) 5_000L else 1000L * (60 - now.get(Calendar.SECOND)).coerceIn(1, 60))
        }
    }
    Column(horizontalAlignment = Alignment.End, modifier = Modifier.tap { if (sleep.active) state.goRoot(Screen.Settings) }) {
        Text(
            "%02d:%02d".format(now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE)),
            style = ts(38.sp, FontWeight.Bold),
        )
        val sleepText = sleepLabel(sleep)
        if (sleepText != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Bedtime, null, tint = JB.Cyan, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(sleepText, style = ts(18.sp, FontWeight.SemiBold, color = JB.Cyan), maxLines = 1)
            }
        } else {
            Text(
                "${DAYS[now.get(Calendar.DAY_OF_WEEK) - 1]}, ${now.get(Calendar.DAY_OF_MONTH)}. ${MONTHS[now.get(Calendar.MONTH)]}",
                style = ts(18.sp, color = Color(0xFFBCBCD0)),
            )
        }
    }
}

/** Kratki opis kraja večeri ("Kraj za 23 min", "Kraj nakon pjesme") ili null kad nije uključen. */
fun sleepLabel(sleep: hr.thestala.jukebox.player.PlaybackManager.Sleep): String? = when {
    sleep.afterTrack -> "Kraj nakon pjesme"
    sleep.at > 0 -> {
        val min = ((sleep.at - android.os.SystemClock.elapsedRealtime()) / 60_000.0).let { kotlin.math.ceil(it).toInt() }.coerceAtLeast(1)
        if (min >= 60) "Kraj za ${min / 60} h ${"%02d".format(min % 60)} min" else "Kraj za $min min"
    }
    else -> null
}

// =====================================================================
// BOČNI IZBORNIK
// =====================================================================
private data class NavItem(val label: String, val icon: ImageVector, val screen: Screen)

private val NAV = listOf(
    NavItem("Početna", Icons.Rounded.Home, Screen.Home),
    NavItem("Žanrovi", Icons.Rounded.MusicNote, Screen.Genres),
    NavItem("Izvođači", Icons.Rounded.Person, Screen.Artists),
    NavItem("Albumi", Icons.Rounded.Album, Screen.Albums),
    NavItem("Playliste", Icons.Rounded.LibraryMusic, Screen.Playlists),
    NavItem("Top hitovi", Icons.Rounded.Star, Screen.TopHits),
    NavItem("Favoriti", Icons.Rounded.Favorite, Screen.Favorites),
    NavItem("Radio", Icons.Rounded.Radio, Screen.Radio),
)

@Composable
fun Sidebar(state: AppState, modifier: Modifier = Modifier) {
    Column(
        modifier
            .width(226.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(18.dp))
            .background(JB.Panel),
    ) {
        Spacer(Modifier.height(26.dp))
        for (item in NAV) {
            val active = state.root == item.screen && state.current != Screen.NowPlaying
            SideItem(item.label, item.icon, active, height = 68) { state.goRoot(item.screen) }
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(1.dp).background(JB.Line))
        Spacer(Modifier.height(6.dp))
        val np = state.current == Screen.NowPlaying
        SideItem("Sada svira", Icons.Rounded.Equalizer, np, height = 58, small = true) { state.open(Screen.NowPlaying) }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun SideItem(label: String, icon: ImageVector, active: Boolean, height: Int, small: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(height.dp)
            .padding(end = 14.dp)
            .then(
                if (active) Modifier
                    .shadow(16.dp, RoundedCornerShape(16.dp), ambientColor = JB.Purple, spotColor = JB.Purple)
                    .clip(RoundedCornerShape(16.dp))
                    .background(JB.ActivePill)
                else Modifier.clip(RoundedCornerShape(16.dp)),
            )
            .tap(onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(26.dp))
            Icon(icon, null, tint = if (active) Color.White else Color(0xFFC9CCE0), modifier = Modifier.size(if (small) 30.dp else 34.dp))
            Spacer(Modifier.width(if (small) 28.dp else 25.dp))
            Text(
                label,
                style = ts(if (small) 19.sp else 22.sp, if (active) FontWeight.SemiBold else FontWeight.Medium, if (active) Color.White else Color(0xFFACB1CA)),
                maxLines = 1,
            )
        }
    }
}

// =====================================================================
// DESNI PANEL: SLJEDEĆE NA REDU
// =====================================================================
@Composable
fun QueuePanel(state: AppState, modifier: Modifier = Modifier) {
    val pm = state.c.player
    val s by pm.state.collectAsState()
    val queue by pm.queue.collectAsState()
    val listState = rememberLazyListState()

    Column(
        modifier
            .width(286.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(18.dp))
            .background(JB.Panel),
    ) {
        Row(
            Modifier.fillMaxWidth().height(70.dp).padding(start = 20.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Sljedeće", style = ts(25.sp, FontWeight.Bold), modifier = Modifier.weight(1f))
            Box(Modifier.size(44.dp).clip(CircleShape).tap { state.open(Screen.NowPlaying) }, contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = JB.Text3, modifier = Modifier.size(24.dp))
            }
        }
        val cur = s.current
        val showCurrent = cur != null && s.source != PlaybackManager.Source.RADIO
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
            if (showCurrent && cur != null) {
                item(key = "cur-${cur.id}") {
                    QueueRow(1, cur.track.title, cur.track.artistText, cur.track.thumbnail, highlighted = true, playing = s.isPlaying, onClick = { state.open(Screen.NowPlaying) })
                }
            }
            val firstAuto = queue.indexOfFirst { it.auto }
            queue.forEachIndexed { i, e ->
                if (i == firstAuto) {
                    item(key = "autolabel") {
                        Text(
                            "AUTOMATSKI NASTAVAK",
                            style = ts(12.sp, FontWeight.Bold, JB.Text3),
                            modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 4.dp),
                        )
                    }
                }
                item(key = e.id) {
                    QueueRow(
                        i + if (showCurrent) 2 else 1,
                        e.track.title,
                        e.track.artistText,
                        e.track.thumbnail,
                        dim = e.auto,
                        onRemove = { pm.remove(e.id) },
                        onClick = { pm.jumpTo(e.id) },
                    )
                }
            }
            if (queue.isEmpty() && !showCurrent) {
                item {
                    Text(
                        "Red je prazan.\nDodirni pjesmu i dodaj je u red.",
                        style = ts(17.sp, color = JB.Text3),
                        modifier = Modifier.padding(20.dp),
                    )
                }
            }
        }
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
            PillButton("Obriši red", Icons.Rounded.DeleteOutline, Modifier.fillMaxWidth(), height = 48.dp) {
                if (queue.isEmpty()) state.toast("Red je već prazan")
                else state.confirm(
                    ConfirmRequest("Obriši red čekanja?", "Pjesma koja trenutno svira nastavlja do kraja.", "Obriši") { pm.clearQueue() },
                )
            }
            PillButton("Promiješaj red", Icons.Rounded.Shuffle, Modifier.fillMaxWidth(), height = 48.dp) {
                pm.shuffleQueue()
                state.toast("Red je promiješan")
            }
        }
    }
}

@Composable
private fun QueueRow(
    number: Int,
    title: String,
    artist: String,
    thumb: String?,
    highlighted: Boolean = false,
    playing: Boolean = false,
    dim: Boolean = false,
    onRemove: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(86.dp)
            .then(if (highlighted) Modifier.background(JB.Highlight) else Modifier)
            .tap(onClick = onClick)
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$number", style = ts(14.sp, color = JB.Text3), modifier = Modifier.width(20.dp), maxLines = 1)
        Artwork(thumb, Modifier.size(56.dp), RoundedCornerShape(7.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = ts(18.sp, FontWeight.SemiBold, if (dim) JB.Text2 else JB.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(artist, style = ts(15.sp, color = JB.Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (highlighted) {
            EqBars(playing, Modifier.padding(horizontal = 10.dp))
        } else if (onRemove != null) {
            Box(Modifier.size(40.dp).clip(CircleShape).tap(onClick = onRemove), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, null, tint = JB.Text3, modifier = Modifier.size(20.dp))
            }
        }
    }
}
