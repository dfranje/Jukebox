package hr.thestala.jukebox.ui.screens

import android.content.Context
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import hr.thestala.jukebox.shared.Launcher
import hr.thestala.jukebox.system.BtAmp
import hr.thestala.jukebox.system.SystemTools
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.ConfirmRequest
import hr.thestala.jukebox.ui.components.Chip
import hr.thestala.jukebox.ui.components.Message
import hr.thestala.jukebox.ui.components.PillButton
import hr.thestala.jukebox.ui.components.tap
import hr.thestala.jukebox.ui.load
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Green = Color(0xFF34D399)

/** Postavi Jukebox kao početni zaslon: preko roota bez pitanja, inače sistemski dijalog. */
fun AppState.makeHome(ctx: Context) {
    c.appScope.launch {
        if (SystemTools.setHomeWithRoot(ctx)) {
            toast("Jukebox je sada početni zaslon")
            systemTick++
        } else {
            requestHomeRole?.invoke() ?: SystemTools.openHomeSettings(ctx)
        }
    }
}

/** Zatraži Bluetooth dozvole ako nedostaju, pa izvrši [then]. */
fun AppState.withBtPermissions(then: () -> Unit = {}) {
    val missing = c.bt.missingPermissions()
    if (missing.isEmpty()) {
        then()
        return
    }
    val req = requestPermissions
    if (req == null) {
        toast("Dozvola za Bluetooth nije odobrena")
        return
    }
    req(missing) { ok ->
        if (ok) then() else toast("Bez dozvole Jukebox ne može upravljati Bluetoothom")
    }
}

fun btIcon(link: BtAmp.Link): ImageVector = when (link) {
    BtAmp.Link.CONNECTED -> Icons.Rounded.BluetoothConnected
    BtAmp.Link.CONNECTING -> Icons.Rounded.BluetoothSearching
    BtAmp.Link.BT_OFF -> Icons.Rounded.BluetoothDisabled
    else -> Icons.Rounded.Bluetooth
}

fun btColor(link: BtAmp.Link): Color = when (link) {
    BtAmp.Link.CONNECTED -> Green
    BtAmp.Link.CONNECTING -> JB.Cyan
    BtAmp.Link.NOT_SET -> JB.Text3
    else -> JB.Danger
}

fun btStateText(st: BtAmp.Status, now: Long, auto: Boolean): String = when (st.link) {
    BtAmp.Link.NOT_SET -> "Pojačalo nije odabrano"
    BtAmp.Link.BT_OFF -> if (auto) "Bluetooth je isključen — uključujem…" else "Bluetooth je isključen"
    BtAmp.Link.CONNECTING -> "Spajanje…"
    BtAmp.Link.CONNECTED -> "Spojeno — zvuk ide na pojačalo"
    BtAmp.Link.DISCONNECTED -> {
        val sec = ((st.nextRetryAt - now) / 1000 + 1).toInt()
        if (auto && st.nextRetryAt > now) "Nije spojeno — novi pokušaj za $sec s" + (if (st.attempts > 1) " (${st.attempts}. pokušaj)" else "")
        else if (auto) "Nije spojeno — spajam…"
        else "Nije spojeno"
    }
}

// =====================================================================
// BLUETOOTH POJAČALO
// =====================================================================
@Composable
fun BluetoothScreen(state: AppState) {
    val ctx = LocalContext.current
    val bt = state.c.bt
    val st by bt.status.collectAsState()
    val bonded by bt.bonded.collectAsState()
    val found by bt.found.collectAsState()
    val settings by state.c.store.settings.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    LaunchedEffect(state.systemTick) { bt.refresh() }
    val missing = remember(state.systemTick, st) { bt.missingPermissions() }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            PageTitle(state, "Bluetooth pojačalo", "Zvuk ide preko Bluetootha na pojačalo; kad veza padne, Jukebox se sam ponovno spaja") {
                PillButton("Android postavke", Icons.Rounded.Settings) {
                    SystemTools.openSettings(ctx, AndroidSettings.ACTION_BLUETOOTH_SETTINGS)
                }
            }
        }
        if (!st.available) {
            item { Message("Ovaj uređaj nema Bluetooth.") }
        } else {
            // ---- stanje pojačala
            item {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(96.dp).clip(CircleShape).background(btColor(st.link).copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(btIcon(st.link), null, tint = btColor(st.link), modifier = Modifier.size(52.dp))
                        }
                        Spacer(Modifier.width(24.dp))
                        Column(Modifier.weight(1f)) {
                            Text("POJAČALO", style = ts(14.sp, FontWeight.Bold, JB.Text3))
                            Text(
                                if (st.link == BtAmp.Link.NOT_SET) "Nije odabrano" else st.ampName,
                                style = ts(30.sp, FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(btStateText(st, now, settings.btAutoReconnect), style = ts(19.sp, FontWeight.Medium, btColor(st.link)))
                            st.message?.let { Text(it, style = ts(16.sp, color = JB.Gold), modifier = Modifier.padding(top = 4.dp)) }
                            if (st.otherAudio.isNotEmpty()) {
                                Text("Spojeno je i: ${st.otherAudio.joinToString()}", style = ts(16.sp, color = JB.Text2), modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                        if (st.link != BtAmp.Link.NOT_SET) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (st.link != BtAmp.Link.CONNECTED) {
                                    PillButton("Spoji sada", Icons.Rounded.Link, primary = true, height = 56.dp) {
                                        state.withBtPermissions { bt.connectNow(manual = true) }
                                    }
                                }
                                PillButton("Zaboravi", Icons.Rounded.LinkOff, height = 56.dp) {
                                    state.confirm(
                                        ConfirmRequest(
                                            "Zaboraviti pojačalo?",
                                            "Jukebox se više neće sam spajati na \"${st.ampName}\". Uparivanje u Androidu ostaje.",
                                            "Zaboravi",
                                        ) { bt.forgetAmp() },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // ---- dozvole
            if (missing.isNotEmpty()) {
                item {
                    Panel {
                        Text("Potrebna je dozvola", style = ts(23.sp, FontWeight.Bold))
                        Text(
                            "Android traži dozvolu da Jukebox vidi i spaja Bluetooth uređaje.",
                            style = ts(17.sp, color = JB.Text2),
                            modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
                        )
                        PillButton("Dopusti Bluetooth", Icons.Rounded.Bluetooth, primary = true) { state.withBtPermissions() }
                    }
                }
            }
            // ---- postavke ponašanja
            item {
                Panel {
                    Text("Kad veza s pojačalom padne", style = ts(23.sp, FontWeight.Bold))
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Ponovno spajanje", style = ts(18.sp, color = JB.Text2), modifier = Modifier.width(220.dp))
                        Chip("Automatski", settings.btAutoReconnect) { state.c.store.updateSettings { it.copy(btAutoReconnect = true) } }
                        Chip("Isključeno", !settings.btAutoReconnect) { state.c.store.updateSettings { it.copy(btAutoReconnect = false) } }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Glazba", style = ts(18.sp, color = JB.Text2), modifier = Modifier.width(220.dp))
                        Chip("Pauziraj dok se ne spoji", settings.btPauseOnDisconnect) { state.c.store.updateSettings { it.copy(btPauseOnDisconnect = true) } }
                        Chip("Nastavi svirati na boxu", !settings.btPauseOnDisconnect) { state.c.store.updateSettings { it.copy(btPauseOnDisconnect = false) } }
                    }
                }
            }
            if (!st.privileged) {
                item {
                    Text(
                        "Jukebox još nije sistemska aplikacija: stanje veze i pauza rade, ali Android možda neće dopustiti da sam spoji pojačalo. " +
                            "Postavke → Sistemska aplikacija → \"Instaliraj kao sistemsku\".",
                        style = ts(16.sp, color = JB.Text3),
                    )
                }
            }
            // ---- upareni uređaji
            item {
                SectionRow("Upareni uređaji", "Dodirni uređaj da postane pojačalo") {
                    PillButton("Osvježi", Icons.Rounded.Refresh, height = 50.dp) { state.withBtPermissions { bt.refresh() } }
                }
            }
            if (!st.enabled) {
                item { Message("Bluetooth je isključen.") }
            } else if (bonded.isEmpty()) {
                item { Message(if (missing.isNotEmpty()) "Dopusti Bluetooth da se prikažu uređaji." else "Nema uparenih uređaja — potraži pojačalo ispod.") }
            }
            items(bonded, key = { "b" + it.address }) { d ->
                DeviceRow(d, selected = d.address.equals(st.ampAddress, ignoreCase = true), link = st.link) {
                    state.withBtPermissions {
                        bt.selectAmp(d)
                        state.toast("Pojačalo: ${d.name}")
                    }
                }
            }
            // ---- novi uređaji
            item {
                SectionRow(
                    "Novi uređaji",
                    if (st.discovering) "Tražim… (pojačalo mora biti u načinu uparivanja)" else "Stavi pojačalo u način uparivanja pa dodirni Traži",
                ) {
                    if (st.discovering) {
                        PillButton("Zaustavi", Icons.Rounded.Stop, height = 50.dp) { bt.stopDiscovery() }
                    } else {
                        PillButton("Traži", Icons.Rounded.Search, primary = true, height = 50.dp) {
                            state.withBtPermissions { bt.startDiscovery()?.let { state.toast(it) } }
                        }
                    }
                }
            }
            items(found, key = { "f" + it.address }) { d ->
                DeviceRow(d, selected = false, link = st.link) {
                    state.withBtPermissions {
                        bt.selectAmp(d)
                        state.toast("Uparujem: ${d.name}")
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(JB.PanelDark)
            .border(1.dp, JB.Line.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .padding(24.dp),
    ) { content() }
}

@Composable
private fun SectionRow(title: String, subtitle: String, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = ts(26.sp, FontWeight.Bold))
            Text(subtitle, style = ts(16.sp, color = JB.Text2))
        }
        actions()
    }
}

@Composable
private fun DeviceRow(d: BtAmp.Dev, selected: Boolean, link: BtAmp.Link, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(84.dp)
            .clip(shape)
            .background(if (selected) JB.Field else JB.Panel)
            .border(1.dp, if (selected) JB.Accent.copy(alpha = 0.7f) else JB.ButtonBorder, shape)
            .tap(onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (d.audio) Icons.Rounded.Headphones else Icons.Rounded.Bluetooth,
            null,
            tint = if (selected) btColor(link) else JB.Text2,
            modifier = Modifier.size(34.dp),
        )
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(d.name, style = ts(21.sp, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(d.address, if (d.audio) "audio" else null, if (d.bonded) "uparen" else "nije uparen").joinToString("  •  "),
                style = ts(15.sp, color = JB.Text3),
            )
        }
        if (selected) {
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(JB.ActivePill).padding(horizontal = 14.dp, vertical = 6.dp)) {
                Text("POJAČALO", style = ts(14.sp, FontWeight.Bold))
            }
        }
    }
}

// =====================================================================
// OSTALE APLIKACIJE (Jukebox je početni zaslon)
// =====================================================================
private class AppTile(val entry: Launcher.AppEntry, val icon: ImageBitmap?)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppsScreen(state: AppState) {
    val ctx = LocalContext.current
    val apps = load("apps", state.systemTick) {
        SystemTools.drawerApps(ctx).map { e ->
            AppTile(e, runCatching { e.icon?.toBitmap(144, 144)?.asImageBitmap() }.getOrNull())
        }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            PageTitle(state, "Aplikacije", "Sve aplikacije na boxu · dugi dodir: podaci o aplikaciji · tipka Home vraća u Jukebox") {
                PillButton("Postavke boxa", Icons.Rounded.Settings) {
                    if (!SystemTools.openBoxSettings(ctx)) state.toast("Postavke boxa se ne mogu otvoriti")
                }
            }
        }
        item {
            Spacer(Modifier.height(10.dp))
            Loaded(apps, empty = { it.isEmpty() }, emptyText = "Nema drugih aplikacija.") { list ->
                CardGrid(list, cols = 8) { a, m ->
                    Column(
                        m
                            .clip(RoundedCornerShape(14.dp))
                            .background(JB.Panel)
                            .combinedClickable(
                                onClick = { if (!SystemTools.open(ctx, a.entry.intent)) state.toast("Aplikacija se ne može otvoriti") },
                                onLongClick = { if (!SystemTools.openAppInfo(ctx, a.entry.pkg)) state.toast("Podaci o aplikaciji se ne mogu otvoriti") },
                            )
                            .padding(vertical = 18.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (a.icon != null) {
                            Image(a.icon, null, Modifier.size(72.dp))
                        } else {
                            Icon(Icons.Rounded.Android, null, tint = JB.Text2, modifier = Modifier.size(72.dp))
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            a.entry.label,
                            style = ts(15.sp, FontWeight.Medium),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
