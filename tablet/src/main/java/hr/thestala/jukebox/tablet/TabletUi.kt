package hr.thestala.jukebox.tablet

import android.widget.Toast
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.RowScope
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Android
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import hr.thestala.jukebox.shared.Launcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import hr.thestala.jukebox.shared.UpdateRelaunch
import hr.thestala.jukebox.shared.Updater
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import hr.thestala.jukebox.shared.KaraokeLyricsView
import hr.thestala.jukebox.shared.RemoteLyrics
import hr.thestala.jukebox.shared.RemoteState
import hr.thestala.jukebox.shared.RemoteTrack
import kotlinx.coroutines.delay
import java.net.Inet4Address
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------- tema

private object C {
    val Bg = Color(0xFF0B0A17)
    val Panel = Color(0xFF16152B)
    val Purple = Color(0xFF9347FA)
    val Blue = Color(0xFF444FFC)
    val Accent = Color(0xFF8B5CF6)
    val Cyan = Color(0xFF38C6F8)
    val Danger = Color(0xFFF0506E)
    val Green = Color(0xFF34D399)
    val Text = Color(0xFFF4F3FB)
    val Text2 = Color(0xFFB4B6CC)
    val Text3 = Color(0xFF7D8099)
    val Soft = Color(0x1FFFFFFF)
    val Grad = Brush.horizontalGradient(listOf(Purple, Color(0xFF5E4BFB), Blue))
}

private val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

private const val VIDEO = "video"
/** Visina donje trake s gumbima. */
private val BOTTOM_BAR = 72.dp
private const val LYRICS = "lyrics"

private val HR: Locale = Locale.forLanguageTag("hr-HR")

// ---------------------------------------------------------------- pomoćno

/** Trenutna pozicija pjesme na boxu (ms): zadnja poslana + vrijeme proteklo od tada. */
private fun positionMs(ui: BoxLink.Ui): Long {
    val st = ui.state ?: return 0L
    var p = (st.position * 1000).toLong()
    // box šalje stanje svake sekunde; između toga tablet sam dodaje proteklo vrijeme
    if (st.playing && !st.loading && ui.status == BoxLink.Status.CONNECTED) {
        p += (SystemClock.elapsedRealtime() - ui.stateAt).coerceIn(0L, 2000L)
    }
    if (st.duration > 0) p = p.coerceAtMost((st.duration * 1000).toLong())
    return p.coerceAtLeast(0L)
}

private fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/** Lokalna IPv4 adresa tableta (za upute na ekranu). */
private fun localIp(): String? = runCatching {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .firstOrNull { it.isSiteLocalAddress }
        ?.hostAddress
}.getOrNull()

/** Vrijednost koja se osvježava svakih [periodMs] (za sat i traku napretka). */
@Composable
private fun rememberNow(periodMs: Long): Long {
    val t by produceState(SystemClock.elapsedRealtime(), periodMs) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(periodMs)
        }
    }
    return t
}

@Composable
private fun T(
    text: String,
    size: TextUnit,
    weight: FontWeight = FontWeight.Normal,
    color: Color = C.Text,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
    spacing: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
) = Text(
    text,
    modifier = modifier,
    fontSize = size,
    fontWeight = weight,
    color = color,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
    textAlign = align,
    letterSpacing = spacing,
    lineHeight = lineHeight,
)

// ---------------------------------------------------------------- korijen

@Composable
fun TabletApp(
    link: BoxLink,
    updater: Updater,
    home: TabletHome,
    videoProvider: () -> TabletVideo,
    /** player ako je već stvoren (za stanje u postavkama; ne stvara ga) */
    existingVideo: () -> TabletVideo? = { null },
) {
    val ui by link.ui.collectAsState()
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Accent,
            background = C.Bg,
            surface = C.Panel,
            onBackground = C.Text,
            onSurface = C.Text,
        ),
    ) {
        ProvideTextStyle(TextStyle(fontFamily = Inter, color = C.Text, letterSpacing = 0.sp)) {
            BoxWithConstraints(Modifier.fillMaxSize().background(C.Bg)) {
                // Sučelje je složeno za 1000x600 (položeno) ili 600x1000 (uspravno) jedinica
                // i skalira se na stvarni ekran — izgleda isto na svakom tabletu.
                val wPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val hPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val landscape = wPx >= hPx
                val d = if (landscape) minOf(wPx / 1000f, hPx / 600f) else minOf(wPx / 600f, hPx / 1000f)
                CompositionLocalProvider(LocalDensity provides Density(d.coerceAtLeast(0.4f), 1f)) {
                    Screen(ui, link, updater, home, videoProvider, existingVideo, landscape)
                }
            }
        }
    }
}

@Composable
private fun Screen(
    ui: BoxLink.Ui,
    link: BoxLink,
    updater: Updater,
    home: TabletHome,
    videoProvider: () -> TabletVideo,
    existingVideo: () -> TabletVideo?,
    landscape: Boolean,
) {
    var showSettings by remember { mutableStateOf(false) }
    var showApps by remember { mutableStateOf(false) }
    // tipka Home (Jukebox Ekran je početni zaslon): natrag na glavni ekran
    LaunchedEffect(home.homePresses) {
        showSettings = false
        showApps = false
    }
    val now = rememberNow(1000)
    val st = ui.state
    val connected = ui.status == BoxLink.Status.CONNECTED
    // nakratko izgubljena veza: ostavi zadnje stanje (s porukom), inače ekran traženja
    val stale = !connected && (st == null || now - ui.stateAt > 20_000)
    val uiNow by rememberUpdatedState(ui)
    val pos: () -> Long = { positionMs(uiNow) }
    val openSettings = { showSettings = true }
    // tekst na tabletu: prati box (otvoren/zatvoren tekst), osim kad se na tabletu dodirne Tekst ili ✕;
    // taj izbor vrijedi dok box opet ne otvori ili zatvori tekst
    val boxLyrics = st?.lyricsOpen == true
    var tabletChoice by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(boxLyrics) { tabletChoice = null }
    val showLyrics = tabletChoice ?: boxLyrics
    val hasLyrics = st != null && st.lyricsKey != null && ui.lyrics?.key == st.lyricsKey

    Box(Modifier.fillMaxSize()) {
        when {
            st == null || stale -> ConnectScreen(ui, link, openSettings)
            showLyrics && st.source == "youtube" -> LyricsScreen(ui, st, pos, { uiNow }, landscape, videoProvider) { tabletChoice = false }
            st.source == "youtube" -> NowPlaying(
                st, ui, pos, landscape, openSettings, hasLyrics,
                // pozadina od isječaka spota (u postavkama se može vratiti naslovnica)
                clipVideo = if (link.clipBackground) videoProvider else null,
                uiNow = { uiNow },
            ) { tabletChoice = true }
            st.source == "radio" -> RadioScreen(st, ui, landscape, openSettings)
            else -> IdleScreen(st, ui, landscape, openSettings)
        }
        if (!connected && !stale && st != null) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 104.dp)
                    .clip(RoundedCornerShape(50)).background(Color(0xE6201A2E))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), color = C.Danger, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                T("Veza s Jukeboxom prekinuta — ponovno spajanje…", 15.sp, FontWeight.SemiBold)
            }
        }
        // nova verzija se preuzima / instalira
        val up by updater.status.collectAsState()
        if (up.phase == Updater.Phase.DOWNLOADING || up.phase == Updater.Phase.INSTALLING) {
            Row(
                Modifier.align(Alignment.TopCenter).padding(top = 14.dp)
                    .clip(RoundedCornerShape(50)).background(Color(0xE6201A2E))
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(14.dp), color = C.Accent, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                T(
                    if (up.phase == Updater.Phase.DOWNLOADING) "Preuzimam novu verziju ${up.latestName}… ${(up.progress * 100).toInt()} %"
                    else "Instaliram novu verziju ${up.latestName}…",
                    14.sp, FontWeight.SemiBold,
                )
            }
        }
    }
    if (showApps) AppsScreen(home, landscape) { showApps = false }
    if (showSettings) SettingsDialog(link, ui, updater, home, existingVideo(), onApps = { showApps = true }) { showSettings = false }
}

// ---------------------------------------------------------------- zajednički dijelovi

@Composable
private fun TopBar(ui: BoxLink.Ui, showClock: Boolean = true) {
    val clock by produceState("") {
        val f = SimpleDateFormat("HH:mm", HR)
        while (true) {
            value = f.format(Date())
            delay(1000)
        }
    }
    val connected = ui.status == BoxLink.Status.CONNECTED
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.logo_icon), null, Modifier.size(28.dp))
        Spacer(Modifier.width(10.dp))
        T(ui.state?.box ?: ui.boxName ?: "Jukebox", 18.sp, FontWeight.Bold, maxLines = 1)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.size(9.dp).clip(CircleShape).background(if (connected) C.Green else C.Danger))
        Spacer(Modifier.weight(1f))
        if (showClock) T(clock, 20.sp, FontWeight.SemiBold, C.Text2)
    }
}

/** Donja traka: na tabletu su svi gumbi dolje — lijevo gumbi ekrana, desno postavke. */
@Composable
private fun BottomBar(onSettings: () -> Unit, buttons: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().height(BOTTOM_BAR).padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        buttons()
        Spacer(Modifier.weight(1f))
        RoundButton(Icons.Rounded.Settings, "Postavke", onSettings)
    }
}

@Composable
private fun RoundButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        Modifier.size(50.dp).clip(CircleShape).background(C.Soft).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, desc, tint = C.Text2, modifier = Modifier.size(25.dp))
    }
}

@Composable
private fun Pill(text: String, icon: ImageVector, primary: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.height(50.dp).clip(RoundedCornerShape(50))
            .background(if (primary) C.Grad else SolidColor(C.Soft))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (primary) Color.White else C.Text, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        T(text, 16.sp, FontWeight.Bold, if (primary) Color.White else C.Text, maxLines = 1)
    }
}

/**
 * Zamućena naslovnica kao pozadina. Slika se učita sitna (40 px) i rastegne, što je
 * mutno na svakom Androidu (Modifier.blur radi tek od Androida 12).
 */
@Composable
private fun Backdrop(url: String?) {
    val ctx = LocalContext.current
    val req = remember(url) {
        url?.let { ImageRequest.Builder(ctx).data(it).size(40).precision(Precision.EXACT).build() }
    }
    Box(Modifier.fillMaxSize()) {
        if (req != null) {
            AsyncImage(
                model = req,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
                modifier = Modifier.fillMaxSize().blur(24.dp).alpha(0.5f),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0x990B0A17), Color(0xE60B0A17), C.Bg)),
            ),
        )
    }
}

/**
 * Pozadina od isječaka spota: utišani YouTube player preko cijelog ekrana, zatamnjen.
 * Isječke (najgledanije dijelove spota) pronađe box. Dok se isječak ne vidi (traži se,
 * skače na sljedeći, glazba je pauzirana) vidi se zamućena naslovnica.
 */
@Composable
private fun ClipBackdrop(video: TabletVideo, thumbnail: String?, uiNow: () -> BoxLink.Ui) {
    val shown by animateFloatAsState(
        if (video.clipVisible) 1f else 0f,
        tween(if (video.clipVisible) 700 else 400),
        label = "isjecak",
    )
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // WebView je veličine ekrana; spot preko cijelog ekrana složi stranica playera (tpCover)
        AndroidView(factory = { video.detach() }, modifier = Modifier.fillMaxSize())
        // zatamnjenje, da naslov i tekst ostanu čitljivi
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0x660B0A17), Color(0x8C0B0A17), Color(0xD90B0A17))),
            ),
        )
        // dodiri ne idu u YouTube player
        Box(
            Modifier.fillMaxSize().clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        )
        if (shown < 1f) {
            Box(Modifier.fillMaxSize().alpha(1f - shown).background(C.Bg)) { Backdrop(thumbnail) }
        }
    }
    LaunchedEffect(video) {
        while (true) {
            val u = uiNow()
            val s = u.state
            val c = s?.clips?.takeIf { it.key == s.videoId && s.source == "youtube" }
            video.clips(
                c?.videoId,
                c?.segments?.map { it.start to it.end } ?: emptyList(),
                s?.playing == true && u.status == BoxLink.Status.CONNECTED,
            )
            delay(200)
        }
    }
    DisposableEffect(video) { onDispose { video.stop() } }
}

@Composable
private fun Cover(url: String?, modifier: Modifier, icon: ImageVector = Icons.Rounded.MusicNote, fit: Boolean = false) {
    Box(modifier.clip(RoundedCornerShape(18.dp)).background(C.Panel), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = C.Text3, modifier = Modifier.fillMaxSize(0.35f))
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize().padding(if (fit) 22.dp else 0.dp),
            )
        }
    }
}

@Composable
private fun Progress(pos: () -> Long, durationSec: Double, playing: Boolean, modifier: Modifier = Modifier, compact: Boolean = false) {
    val p = rememberNow(250).let { pos() }
    val d = (durationSec * 1000).toLong()
    val f = if (d > 0) (p.toFloat() / d).coerceIn(0f, 1f) else 0f
    val bar = @Composable { m: Modifier ->
        Box(m.height(if (compact) 6.dp else 8.dp).clip(RoundedCornerShape(50)).background(Color(0x33FFFFFF))) {
            Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(RoundedCornerShape(50)).background(C.Grad))
        }
    }
    if (compact) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            T(fmt(p), 14.sp, FontWeight.SemiBold, C.Text2)
            Spacer(Modifier.width(12.dp))
            bar(Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            T(if (d > 0) fmt(d) else "", 14.sp, FontWeight.SemiBold, C.Text3)
        }
    } else {
        Column(modifier) {
            bar(Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(fmt(p), 15.sp, FontWeight.SemiBold, C.Text2)
                Spacer(Modifier.weight(1f))
                Icon(
                    if (playing) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    null,
                    tint = C.Text3,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.weight(1f))
                T(if (d > 0) fmt(d) else "", 15.sp, FontWeight.SemiBold, C.Text3)
            }
        }
    }
}

@Composable
private fun Label(text: String, color: Color = C.Cyan) =
    T(text, 14.sp, FontWeight.Bold, color, spacing = 2.sp)

@Composable
private fun NextList(items: List<RemoteTrack>, max: Int) {
    if (items.isEmpty()) return
    Label("SLJEDEĆE", C.Text3)
    Spacer(Modifier.height(10.dp))
    for (t in items.take(max)) {
        Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(t.thumbnail, Modifier.size(46.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                T(t.title, 17.sp, FontWeight.Bold, maxLines = 1)
                if (t.artist.isNotBlank()) T(t.artist, 14.sp, color = C.Text3, maxLines = 1)
            }
        }
    }
}

// ---------------------------------------------------------------- ekrani

@Composable
private fun ConnectScreen(ui: BoxLink.Ui, link: BoxLink, onSettings: () -> Unit) {
    val ip = remember(ui.status) { localIp() }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(painterResource(R.drawable.logo_icon), null, Modifier.size(96.dp))
            Spacer(Modifier.height(18.dp))
            T("Jukebox Ekran", 34.sp, FontWeight.ExtraBold)
            Spacer(Modifier.height(30.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(22.dp), color = C.Accent, strokeWidth = 3.dp)
                Spacer(Modifier.width(14.dp))
                T(
                    when (ui.status) {
                        BoxLink.Status.SEARCHING -> if (ui.lost) "Veza prekinuta — tražim Jukebox…" else "Tražim Jukebox na mreži…"
                        BoxLink.Status.CONNECTING -> "Spajam se na ${ui.host ?: "Jukebox"}…"
                        BoxLink.Status.CONNECTED -> "Spojeno — čekam podatke…"
                    },
                    20.sp, FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(14.dp))
            T(
                "Tablet i Jukebox moraju biti na istoj Wi-Fi mreži.\nNa Jukeboxu: Postavke → Tablet zaslon → Uključeno.",
                16.sp, color = C.Text3, align = TextAlign.Center, lineHeight = 24.sp,
            )
            Spacer(Modifier.height(18.dp))
            val manual = link.manualHost
            T(
                buildString {
                    append("IP tableta: ").append(ip ?: "nije spojen na mrežu")
                    if (manual.isNotBlank()) append("   ·   ručna adresa boxa: ").append(manual)
                },
                14.sp, color = C.Text3, align = TextAlign.Center,
            )
        }
        BottomBar(onSettings) {
            Pill("Upiši adresu boxa ručno", Icons.Rounded.Edit, onClick = onSettings)
        }
    }
}

@Composable
private fun IdleScreen(st: RemoteState, ui: BoxLink.Ui, landscape: Boolean, onSettings: () -> Unit) {
    val time by produceState("" to "") {
        val tf = SimpleDateFormat("HH:mm", HR)
        val df = SimpleDateFormat("EEEE, d. MMMM", HR)
        while (true) {
            val d = Date()
            value = tf.format(d) to df.format(d).replaceFirstChar { it.titlecase(HR) }
            delay(1000)
        }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(ui, showClock = false)
        Column(
            Modifier.fillMaxWidth().weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            T(time.first, if (landscape) 150.sp else 130.sp, FontWeight.ExtraBold, lineHeight = 160.sp)
            T(time.second, 26.sp, FontWeight.SemiBold, C.Text2)
            Spacer(Modifier.height(40.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.MusicNote, null, tint = C.Text3, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                T(if (st.loading) "Pokrećem…" else "Ništa ne svira", 20.sp, FontWeight.SemiBold, C.Text3)
            }
        }
        BottomBar(onSettings)
    }
}

@Composable
private fun NowPlaying(
    st: RemoteState,
    ui: BoxLink.Ui,
    pos: () -> Long,
    landscape: Boolean,
    onSettings: () -> Unit,
    hasLyrics: Boolean,
    clipVideo: (() -> TabletVideo)?,
    uiNow: () -> BoxLink.Ui,
    onLyrics: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        if (clipVideo != null) {
            val video = remember { clipVideo() }
            ClipBackdrop(video, st.thumbnail, uiNow)
        } else {
            Backdrop(st.thumbnail)
        }
        Column(Modifier.fillMaxSize()) {
            TopBar(ui)
            if (landscape) {
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds().padding(start = 40.dp, end = 40.dp, bottom = 6.dp)) {
                    val side = min(maxHeight * 0.95f, maxWidth * 0.42f)
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Cover(st.thumbnail, Modifier.size(side))
                        Spacer(Modifier.width(40.dp))
                        Column(Modifier.weight(1f)) { SongInfo(st, pos, false) }
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().weight(1f).clipToBounds().padding(start = 36.dp, end = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(10.dp))
                    Cover(st.thumbnail, Modifier.fillMaxWidth(0.72f).aspectRatio(1f))
                    Spacer(Modifier.height(28.dp))
                    Column(Modifier.fillMaxWidth()) { SongInfo(st, pos, true) }
                }
            }
            // tekst je pronađen: dodir ga otvori na tabletu (box i pjesma se ne diraju)
            BottomBar(onSettings) {
                if (hasLyrics) Pill("Tekst pjesme", Icons.Rounded.Lyrics, primary = true, onClick = onLyrics)
            }
        }
    }
}

@Composable
private fun ColumnScope.SongInfo(st: RemoteState, pos: () -> Long, portrait: Boolean) {
    Label(if (st.loading) "UČITAVAM…" else if (st.playing) "SADA SVIRA" else "PAUZIRANO")
    Spacer(Modifier.height(10.dp))
    T(st.title ?: "", 38.sp, FontWeight.ExtraBold, maxLines = 2, lineHeight = 45.sp)
    Spacer(Modifier.height(6.dp))
    T(st.artist ?: "", 24.sp, FontWeight.SemiBold, C.Text2, maxLines = 2)
    if (!st.album.isNullOrBlank()) T(st.album, 16.sp, color = C.Text3, maxLines = 1)
    Spacer(Modifier.height(24.dp))
    Progress(pos, st.duration, st.playing, Modifier.fillMaxWidth())
    Spacer(Modifier.height(22.dp))
    NextList(st.next, if (portrait) 4 else 3)
}

@Composable
private fun RadioScreen(st: RemoteState, ui: BoxLink.Ui, landscape: Boolean, onSettings: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Backdrop(null)
        Column(Modifier.fillMaxSize()) {
            TopBar(ui)
            val info = @Composable { center: Boolean ->
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Color(0x33F0506E)).padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(C.Danger))
                    Spacer(Modifier.width(8.dp))
                    T("RADIO UŽIVO", 14.sp, FontWeight.Bold, spacing = 2.sp)
                }
                Spacer(Modifier.height(16.dp))
                val align = if (center) TextAlign.Center else TextAlign.Start
                T(st.station ?: "Radio", 40.sp, FontWeight.ExtraBold, maxLines = 2, align = align, lineHeight = 46.sp)
                if (!st.radioTitle.isNullOrBlank()) {
                    Spacer(Modifier.height(14.dp))
                    T(st.radioTitle, 26.sp, FontWeight.SemiBold, C.Text2, maxLines = 3, align = align, lineHeight = 34.sp)
                }
                if (!st.playing) {
                    Spacer(Modifier.height(14.dp))
                    T(if (st.loading) "Spajam se…" else "Pauzirano", 18.sp, FontWeight.SemiBold, C.Text3)
                }
            }
            if (landscape) {
                Row(
                    Modifier.fillMaxWidth().weight(1f).clipToBounds().padding(start = 48.dp, end = 48.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(st.stationLogo, Modifier.size(300.dp), Icons.Rounded.Radio, fit = true)
                    Spacer(Modifier.width(44.dp))
                    Column(Modifier.weight(1f)) { info(false) }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().weight(1f).clipToBounds().padding(horizontal = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Cover(st.stationLogo, Modifier.size(320.dp), Icons.Rounded.Radio, fit = true)
                    Spacer(Modifier.height(36.dp))
                    info(true)
                }
            }
            BottomBar(onSettings)
        }
    }
}

// ---------------------------------------------------------------- tekst pjesme

@Composable
private fun LyricsScreen(
    ui: BoxLink.Ui,
    st: RemoteState,
    pos: () -> Long,
    uiNow: () -> BoxLink.Ui,
    landscape: Boolean,
    videoProvider: () -> TabletVideo,
    onClose: () -> Unit,
) {
    val video = remember { videoProvider() }
    // Tekst ili utišani video (dodir na Tekst/Video); prvo tekst
    var localView by remember { mutableStateOf<String?>(null) }
    val lyrics: RemoteLyrics? = ui.lyrics?.takeIf {
        st.lyricsKey != null && it.key == st.lyricsKey && (it.synced.isNotEmpty() || !it.plain.isNullOrBlank())
    }
    val canVideo = st.videoId != null && st.videoId != video.failedVideo
    val hasLyrics = lyrics != null
    var view = localView ?: LYRICS
    if (view == LYRICS && !hasLyrics && canVideo) view = VIDEO
    if (view == VIDEO && !canVideo) view = LYRICS

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        LyricsHeader(st)
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                view == VIDEO -> MutedVideo(video, uiNow)
                lyrics != null -> KaraokeLyricsView(
                    synced = lyrics.synced,
                    plain = lyrics.plain,
                    positionMs = { pos() - (uiNow().state?.offsetMs ?: 0) },
                    durationMs = (st.duration * 1000).toLong(),
                    modifier = Modifier.fillMaxSize(),
                    fontSize = if (landscape) 44.sp else 38.sp,
                    lineGap = 14.dp,
                )
                else -> NoLyrics(st)
            }
        }
        // dolje: napredak pjesme, pa gumbi (Tekst / Video, Zatvori)
        Column(Modifier.fillMaxWidth().background(Color(0xFF0B0A17)).padding(start = 24.dp, end = 22.dp, top = 10.dp, bottom = 8.dp)) {
            Progress(pos, st.duration, st.playing, Modifier.fillMaxWidth(), compact = true)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val n = st.next.firstOrNull()
                T(
                    if (n == null) "" else "Sljedeće: ${n.title}" + if (n.artist.isNotBlank()) " — ${n.artist}" else "",
                    14.sp, color = C.Text3, maxLines = if (landscape) 1 else 2, modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Row(Modifier.clip(RoundedCornerShape(50)).background(C.Soft).padding(3.dp)) {
                    Seg("Tekst", Icons.Rounded.FormatAlignCenter, view == LYRICS, hasLyrics) { localView = LYRICS }
                    Seg("Video", Icons.Rounded.Movie, view == VIDEO, canVideo) { localView = VIDEO }
                }
                Spacer(Modifier.width(10.dp))
                Pill("Zatvori", Icons.Rounded.Close, onClick = onClose)
            }
        }
    }
}

@Composable
private fun LyricsHeader(st: RemoteState) {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF0B0A17)).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(C.Grad).padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Lyrics, null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            T("TEKST", 15.sp, FontWeight.ExtraBold, Color.White, spacing = 1.5.sp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            T(st.title ?: "", 22.sp, FontWeight.ExtraBold, maxLines = 1)
            T(st.artist ?: "", 15.sp, FontWeight.SemiBold, C.Text2, maxLines = 1)
        }
    }
}

@Composable
private fun Seg(text: String, icon: ImageVector, active: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (active) C.Grad else SolidColor(Color.Transparent))
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.35f)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = C.Text, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        T(text, 14.sp, FontWeight.Bold)
    }
}

@Composable
private fun MutedVideo(video: TabletVideo, uiNow: () -> BoxLink.Ui) {
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(16f / 9f)) {
            AndroidView(factory = { video.detach() }, modifier = Modifier.fillMaxSize())
            // dodiri ne idu u YouTube player (bez reklama/poveznica na tabletu)
            Box(
                Modifier.fillMaxSize().clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            )
            if (!video.ready) {
                CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp), color = C.Accent)
            }
        }
    }
    LaunchedEffect(video) {
        while (true) {
            val u = uiNow()
            val s = u.state
            video.sync(s?.videoId, positionMs(u) / 1000.0, s?.playing == true && u.status == BoxLink.Status.CONNECTED)
            delay(400)
        }
    }
    DisposableEffect(video) { onDispose { video.stop() } }
}

@Composable
private fun NoLyrics(st: RemoteState) {
    Box(Modifier.fillMaxSize().background(C.Bg)) {
        Backdrop(st.thumbnail)
        Column(
            Modifier.fillMaxSize().padding(30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Cover(st.thumbnail, Modifier.size(200.dp))
            Spacer(Modifier.height(24.dp))
            T(st.title ?: "", 32.sp, FontWeight.ExtraBold, maxLines = 2, align = TextAlign.Center)
            T(st.artist ?: "", 20.sp, FontWeight.SemiBold, C.Text2, maxLines = 1, align = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            T(
                if (st.loading) "Učitavam…" else "Za ovu pjesmu nema teksta",
                18.sp, FontWeight.SemiBold, C.Text3, align = TextAlign.Center,
            )
        }
    }
}

// ---------------------------------------------------------------- postavke

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsDialog(
    link: BoxLink,
    ui: BoxLink.Ui,
    updater: Updater,
    home: TabletHome,
    video: TabletVideo?,
    onApps: () -> Unit,
    onClose: () -> Unit,
) {
    var text by remember { mutableStateOf(link.sessionHost ?: link.manualHost) }
    val up by updater.status.collectAsState()
    val needsPermission = remember(up.phase, home.tick) { updater.needsInstallPermission() }
    val ctx = LocalContext.current
    // Android 10+: bez ovoga se aplikacija nakon nadogradnje ne može sama ponovno otvoriti
    val needsRelaunch = remember(up.phase, home.tick) { UpdateRelaunch.needsPermission(ctx) }
    val isHome = remember(home.tick) { home.isHome() }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = C.Panel,
        title = { T("Postavke", 22.sp, FontWeight.ExtraBold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Label("ADRESA JUKEBOXA")
                Spacer(Modifier.height(6.dp))
                T(
                    "Tablet sam pronađe Jukebox na istoj Wi-Fi mreži. Ako to ne uspije, upiši IP adresu boxa " +
                        "(piše na Jukeboxu u Postavke → Tablet zaslon).",
                    15.sp, color = C.Text2, lineHeight = 21.sp,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isLetterOrDigit() || c in ".:-" } },
                    singleLine = true,
                    placeholder = { Text("npr. 192.168.1.50") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                T(
                    when (ui.status) {
                        BoxLink.Status.CONNECTED -> "Spojeno: ${ui.state?.box ?: ui.boxName ?: "Jukebox"} (${ui.host})"
                        BoxLink.Status.CONNECTING -> "Spajam se na ${ui.host}…"
                        BoxLink.Status.SEARCHING -> "Tražim Jukebox…"
                    },
                    14.sp, color = C.Text3,
                )

                Spacer(Modifier.height(20.dp))
                Label("POČETNI ZASLON")
                Spacer(Modifier.height(6.dp))
                T(
                    if (isHome) "Jukebox Ekran je početni zaslon: tablet ga sam otvori kad se upali, a tipka Home vraća ovamo."
                    else "Postavi Jukebox Ekran kao početni zaslon pa će ga tablet sam otvoriti kad se upali.",
                    14.sp, color = C.Text2, lineHeight = 20.sp,
                )
                FlowRow {
                    if (isHome) {
                        TextButton(onClick = { home.changeHome() }) { Text("Promijeni početni zaslon") }
                    } else {
                        TextButton(onClick = { home.requestHome() }) { Text("Postavi kao početni zaslon") }
                    }
                    TextButton(onClick = { onClose(); onApps() }) { Text("Aplikacije") }
                    TextButton(onClick = { home.openTabletSettings() }) { Text("Postavke tableta") }
                }

                Spacer(Modifier.height(12.dp))
                Label("POZADINA")
                Spacer(Modifier.height(6.dp))
                T(
                    if (link.clipBackground) "Dok svira pjesma, iza naslova se bez zvuka vrte najgledaniji dijelovi njezina spota."
                    else "Iza naslova je zamućena naslovnica pjesme.",
                    14.sp, color = C.Text2, lineHeight = 20.sp,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.clip(RoundedCornerShape(50)).background(C.Soft).padding(3.dp)) {
                    Seg("Isječci spota", Icons.Rounded.Movie, link.clipBackground, true) { link.clipBackground = true }
                    Seg("Naslovnica", Icons.Rounded.Image, !link.clipBackground, true) { link.clipBackground = false }
                }
                if (link.clipBackground) {
                    // što box šalje i što player radi: kad pozadina ne radi, ovdje piše zašto
                    val st = ui.state
                    val c = st?.clips?.takeIf { it.key == st.videoId }
                    Spacer(Modifier.height(6.dp))
                    T(
                        when {
                            st?.source != "youtube" -> "Isječci: ništa ne svira s YouTubea."
                            c == null -> "Isječci: box još nije pronašao spot (ili ga nema, ili je na boxu starija verzija)."
                            else -> "Isječci: spot ${c.videoId}, ${c.segments.size} isječaka. Player: ${video?.status ?: "nije pokrenut"}."
                        },
                        12.sp, color = C.Text3, lineHeight = 17.sp,
                    )
                }

                Spacer(Modifier.height(20.dp))
                Label("NADOGRADNJA")
                Spacer(Modifier.height(6.dp))
                T(
                    "Verzija ${updater.currentName} · " + when (up.phase) {
                        Updater.Phase.CHECKING -> "provjeravam ima li nova…"
                        Updater.Phase.UP_TO_DATE -> "najnovija"
                        Updater.Phase.DOWNLOADING -> "preuzimam ${up.latestName}… ${(up.progress * 100).toInt()} %"
                        Updater.Phase.READY -> "preuzeta je ${up.latestName}" + (up.error?.let { " ($it)" } ?: "")
                        Updater.Phase.INSTALLING -> "instaliram ${up.latestName}…"
                        Updater.Phase.ERROR -> up.error ?: "nadogradnja nije uspjela"
                        Updater.Phase.IDLE -> "nove verzije se instaliraju same"
                    },
                    14.sp, color = C.Text2, lineHeight = 20.sp,
                )
                FlowRow {
                    TextButton(onClick = { updater.checkNow(installAfter = true) }) {
                        Text(if (up.phase == Updater.Phase.READY) "Instaliraj sada" else "Provjeri nadogradnju")
                    }
                    if (needsPermission) {
                        TextButton(onClick = { updater.openInstallPermission() }) { Text("Dopusti instaliranje") }
                    }
                    if (needsRelaunch) {
                        TextButton(onClick = {
                            if (!UpdateRelaunch.openPermission(ctx)) {
                                Toast.makeText(ctx, "Tablet nema tu postavku", Toast.LENGTH_LONG).show()
                            }
                        }) { Text("Dopusti ponovno otvaranje") }
                    }
                }
                if (needsRelaunch) {
                    T(
                        "Da se Jukebox Ekran nakon nadogradnje sam ponovno otvori, dopusti mu \u201ePrikaz iznad drugih aplikacija\u201d.",
                        13.sp, color = C.Text3, lineHeight = 18.sp,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                link.sessionHost = null
                link.manualHost = text
                onClose()
            }) { Text("Spremi") }
        },
        dismissButton = {
            TextButton(onClick = {
                link.sessionHost = null
                link.manualHost = ""
                onClose()
            }) { Text("Automatski") }
        },
    )
}

// ---------------------------------------------------------------- ostale aplikacije

private class AppTile(val app: Launcher.AppEntry, val icon: ImageBitmap?)

/** Ostale aplikacije na tabletu (Jukebox Ekran je početni zaslon pa se odavde otvaraju). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppsScreen(home: TabletHome, landscape: Boolean, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val apps by produceState<List<AppTile>?>(null, home.tick) {
        value = withContext(Dispatchers.IO) {
            home.apps().map { AppTile(it, runCatching { it.icon?.toBitmap(128, 128)?.asImageBitmap() }.getOrNull()) }
        }
    }
    Column(
        Modifier.fillMaxSize().background(C.Bg)
            // dodiri ne prolaze do ekrana ispod
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
            .padding(start = 26.dp, end = 22.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            T("Aplikacije", 24.sp, FontWeight.ExtraBold)
            Spacer(Modifier.width(16.dp))
            T("dugi dodir: podaci o aplikaciji", 14.sp, color = C.Text3, maxLines = 1)
        }
        val list = apps
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = C.Accent)
                }
                list.isEmpty() -> T("Nema drugih aplikacija.", 16.sp, color = C.Text2)
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(if (landscape) 7 else 4),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(list, key = { it.app.pkg }) { a ->
                        Column(
                            Modifier.clip(RoundedCornerShape(14.dp)).background(C.Panel)
                                .combinedClickable(onClick = { home.open(a.app) }, onLongClick = { home.openAppInfo(a.app) })
                                .padding(vertical = 14.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (a.icon != null) {
                                Image(a.icon, null, Modifier.size(56.dp))
                            } else {
                                Icon(Icons.Rounded.Android, null, tint = C.Text2, modifier = Modifier.size(56.dp))
                            }
                            Spacer(Modifier.height(8.dp))
                            T(a.app.label, 13.sp, FontWeight.Medium, maxLines = 2, align = TextAlign.Center)
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(8.dp)) }
                }
            }
        }
        // gumbi dolje, kao i na ostalim ekranima tableta
        Row(
            Modifier.fillMaxWidth().height(BOTTOM_BAR),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Pill("Postavke tableta", Icons.Rounded.Settings) { home.openTabletSettings() }
            Spacer(Modifier.weight(1f))
            Pill("Zatvori", Icons.Rounded.Close, onClick = onClose)
        }
    }
}
