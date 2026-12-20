package hr.thestala.jukebox.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.provider.Settings as AndroidSettings
import hr.thestala.jukebox.BuildConfig
import hr.thestala.jukebox.remote.DisplayServer
import hr.thestala.jukebox.shared.UpdateRelaunch
import hr.thestala.jukebox.shared.Updater
import hr.thestala.jukebox.system.BtAmp
import hr.thestala.jukebox.system.Root
import hr.thestala.jukebox.system.SystemTools
import hr.thestala.jukebox.ui.Screen
import kotlinx.coroutines.launch
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.ConfirmRequest
import hr.thestala.jukebox.ui.components.Chip
import hr.thestala.jukebox.ui.components.sleepLabel
import hr.thestala.jukebox.player.PlaybackManager
import hr.thestala.jukebox.ui.components.PillButton
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts

private val SLEEP_CHOICES = listOf(15 to "15 min", 30 to "30 min", 60 to "1 h", 90 to "1,5 h", 120 to "2 h")

private val ORIGINS = listOf(
    "" to "Adresa aplikacije (zadano)",
    "https://www.youtube-nocookie.com" to "youtube-nocookie.com",
    "https://localhost" to "localhost",
)

@Composable
fun SettingsScreen(state: AppState) {
    val store = state.c.store
    val settings by store.settings.collectAsState()
    val ctx = LocalContext.current
    val bt by state.c.bt.status.collectAsState()
    val isHome = remember(state.systemTick) { SystemTools.isDefaultHome(ctx) }
    val isSystem = remember(state.systemTick) { SystemTools.isSystemApp(ctx) }
    val privileged = remember(state.systemTick) { SystemTools.hasPrivilegedBluetooth(ctx) }
    val hasRoot = remember(state.systemTick) { Root.available() }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { PageTitle(state, "Postavke", "Jukebox ${BuildConfig.VERSION_NAME}") }

        item {
            // Jukebox je početni zaslon (launcher): odavde se otvara sve ostalo na boxu
            val homes = remember(state.systemTick) { SystemTools.otherHomes(ctx) }
            SettingCard(
                "Android box",
                if (isHome) "Jukebox je početni zaslon, pa se ostale aplikacije i postavke boxa otvaraju odavde. Tipka Home uvijek vraća u Jukebox."
                else "Ostale aplikacije i postavke Android boxa.",
            ) {
                PillButton("Aplikacije", Icons.Rounded.Apps, primary = true) { state.open(Screen.Apps) }
                PillButton("Postavke boxa", Icons.Rounded.Settings) {
                    if (!SystemTools.openBoxSettings(ctx)) state.toast("Postavke boxa se ne mogu otvoriti")
                }
                PillButton("Wi-Fi", Icons.Rounded.Wifi) { SystemTools.openSettings(ctx, AndroidSettings.ACTION_WIFI_SETTINGS) }
                PillButton("Bluetooth", Icons.Rounded.Bluetooth) { SystemTools.openSettings(ctx, AndroidSettings.ACTION_BLUETOOTH_SETTINGS) }
                for (h in homes.take(2)) {
                    PillButton(h.label, Icons.Rounded.Home) {
                        if (!SystemTools.open(ctx, h.intent)) state.toast("${h.label} se ne može otvoriti")
                    }
                }
            }
        }

        item {
            // nove verzije s GitHuba (box i tablet se nadograđuju sami)
            val u = state.c.updater
            val up by u.status.collectAsState()
            val needsPermission = remember(state.systemTick, up.phase) { u.needsInstallPermission() }
            // Android 10+: bez ovoga se Jukebox nakon nadogradnje ne može sam ponovno otvoriti
            val needsRelaunch = remember(state.systemTick, up.phase) { UpdateRelaunch.needsPermission(ctx) }
            val checked = remember(up.checkedAt) {
                if (up.checkedAt > 0) java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(java.util.Date(up.checkedAt)) else null
            }
            val text = when (up.phase) {
                Updater.Phase.CHECKING -> "Provjeravam ima li nova verzija…"
                Updater.Phase.UP_TO_DATE -> "Ovo je najnovija verzija" + (checked?.let { " (provjereno u $it)" } ?: "") + "."
                Updater.Phase.DOWNLOADING -> "Preuzimam verziju ${up.latestName}… ${(up.progress * 100).toInt()} %"
                Updater.Phase.READY -> "Verzija ${up.latestName} je preuzeta. " +
                    (up.error?.let { "$it. " } ?: "") +
                    (if (settings.autoUpdate) "Instalirat će se sama kad glazba ne svira barem 10 minuta." else "Instaliraj je kad ti odgovara.")
                Updater.Phase.INSTALLING -> "Instaliram verziju ${up.latestName}… Jukebox će se sam ponovno pokrenuti."
                Updater.Phase.ERROR -> up.error ?: "Nadogradnja nije uspjela."
                Updater.Phase.IDLE ->
                    if (settings.autoUpdate) "Nove verzije se same preuzimaju s GitHuba i instaliraju kad glazba ne svira."
                    else "Automatske nadogradnje su isključene."
            }
            val relaunchHint = if (needsRelaunch) {
                " Da se Jukebox nakon nadogradnje sam ponovno otvori, dopusti mu \u201ePrikaz iznad drugih aplikacija\u201d."
            } else ""
            SettingCard("Nadogradnja", "Instalirana verzija ${u.currentName}. $text$relaunchHint") {
                if (up.phase == Updater.Phase.READY) {
                    PillButton("Instaliraj sada", Icons.Rounded.SystemUpdate, primary = true) { u.installNow() }
                }
                PillButton("Provjeri sada", Icons.Rounded.Refresh) { u.checkNow() }
                if (needsPermission) {
                    PillButton("Dopusti instaliranje", Icons.Rounded.Security) { u.openInstallPermission() }
                }
                if (needsRelaunch) {
                    PillButton("Dopusti ponovno otvaranje", Icons.Rounded.Security) {
                        state.c.appScope.launch {
                            // na rootanom boxu bez pitanja, inače Androidove postavke
                            val pkg = ctx.packageName
                            if (hasRoot && Root.run("appops set ${Root.quote(pkg)} SYSTEM_ALERT_WINDOW allow", 20_000).ok &&
                                !UpdateRelaunch.needsPermission(ctx)
                            ) {
                                state.toast("Dopušteno: Jukebox će se nakon nadogradnje sam ponovno otvoriti")
                                state.systemTick++
                            } else if (!UpdateRelaunch.openPermission(ctx)) {
                                state.toast("Box nema tu postavku \u2014 upute su u README-u (adb)")
                            }
                        }
                    }
                }
                Chip("Automatski", settings.autoUpdate) { store.updateSettings { it.copy(autoUpdate = true) } }
                Chip("Ručno", !settings.autoUpdate) { store.updateSettings { it.copy(autoUpdate = false) } }
            }
        }

        item {
            val sleep by state.c.player.sleep.collectAsState()
            val ps by state.c.player.state.collectAsState()
            val label = sleepLabel(sleep)
            SettingCard(
                "Kraj večeri",
                when {
                    sleep.afterTrack -> "Glazba se stiša i stane kad završi pjesma koja svira. Red čekanja ostaje za sljedeći put."
                    label != null -> "$label: glazba se polako stiša i stane. Red čekanja ostaje za sljedeći put."
                    else -> "Glazba se u odabrano vrijeme polako stiša i stane, umjesto da naglo utihne."
                },
            ) {
                Chip("Isključeno", !sleep.active) { state.c.player.cancelSleep() }
                if (ps.source != PlaybackManager.Source.RADIO) {
                    Chip("Nakon ove pjesme", sleep.afterTrack) { state.c.player.sleepAfterTrack() }
                }
                for ((min, text) in SLEEP_CHOICES) {
                    Chip(text, sleep.at > 0 && sleep.minutes == min) { state.c.player.sleepIn(min) }
                }
            }
        }

        item {
            SettingCard(
                "Bluetooth pojačalo",
                when {
                    !bt.available -> "Ovaj uređaj nema Bluetooth."
                    bt.link == BtAmp.Link.NOT_SET -> "Odaberi pojačalo na koje ide zvuk. Kad veza padne, Jukebox se sam ponovno spaja."
                    else -> "${bt.ampName}: ${btStateText(bt, System.currentTimeMillis(), settings.btAutoReconnect)}"
                },
            ) {
                PillButton(if (bt.link == BtAmp.Link.NOT_SET) "Odaberi pojačalo" else "Otvori", btIcon(bt.link), primary = bt.link == BtAmp.Link.NOT_SET) {
                    state.open(Screen.Bluetooth)
                }
            }
        }
        item {
            val tablets by state.c.display.clientCount.collectAsState()
            val ips = remember(state.systemTick, tablets) { DisplayServer.localAddresses() }
            SettingCard(
                "Tablet zaslon (Jukebox Ekran)",
                if (!settings.tabletDisplay) "Isključeno — tablet ne može vidjeti što svira."
                else "Tablet na istoj mreži sam pronađe Jukebox i prikazuje što svira, a kad pjesma ima tekst, i tekst. " +
                    (if (tablets > 0) "Spojeno tableta: $tablets." else "Nijedan tablet nije spojen.") +
                    (ips.firstOrNull()?.let { "  Adresa boxa: $it" } ?: ""),
            ) {
                Chip("Uključeno", settings.tabletDisplay) { store.updateSettings { it.copy(tabletDisplay = true) } }
                Chip("Isključeno", !settings.tabletDisplay) { store.updateSettings { it.copy(tabletDisplay = false) } }
            }
        }
        item {
            SettingCard(
                "Početni zaslon",
                if (isHome) "Jukebox je početni zaslon boxa: otvara se nakon uključivanja, a tipka Home vraća u Jukebox."
                else "Jukebox još nije početni zaslon boxa.",
            ) {
                if (!isHome) {
                    PillButton("Postavi kao početni zaslon", Icons.Rounded.Home, primary = true) { state.makeHome(ctx) }
                } else {
                    PillButton("Promijeni početni zaslon", Icons.Rounded.Home) { SystemTools.openHomeSettings(ctx) }
                }
            }
        }
        item {
            SettingCard(
                "Sistemska aplikacija",
                when {
                    privileged -> "Jukebox je povlaštena sistemska aplikacija — sam spaja Bluetooth pojačalo. ✓"
                    isSystem -> "Jukebox je sistemska aplikacija, ali bez povlaštenih ovlasti (nije u priv-app)."
                    hasRoot -> "Jukebox je obična aplikacija. Kao sistemska (preko Magiska) može sam spajati pojačalo."
                    else -> "Jukebox je obična aplikacija. Root (su) nije pronađen — vidi ručne upute u README."
                },
            ) {
                if (!privileged) {
                    PillButton("Instaliraj kao sistemsku", Icons.Rounded.Security, primary = hasRoot) {
                        state.confirm(
                            ConfirmRequest(
                                "Instalirati kao sistemsku aplikaciju?",
                                "Preko Magiska (root) Jukebox postaje povlaštena sistemska aplikacija pa može sam spajati Bluetooth pojačalo. " +
                                    "Ne mijenja se /system: modul \"Jukebox\" se može ukloniti u Magisku. Nakon instalacije box treba ponovno pokrenuti.",
                                "Instaliraj",
                                danger = false,
                            ) {
                                state.toast("Instaliram… (odobri root ako box pita)")
                                state.c.appScope.launch {
                                    SystemTools.installAsSystemModule(ctx)
                                        .onSuccess { m ->
                                            state.confirm(
                                                ConfirmRequest("Gotovo", m, "Ponovno pokreni", danger = false) {
                                                    state.c.appScope.launch { SystemTools.reboot() }
                                                },
                                            )
                                        }
                                        .onFailure { e ->
                                            state.confirm(ConfirmRequest("Nije uspjelo", e.message ?: "Greška", "U redu", danger = false) {})
                                        }
                                }
                            },
                        )
                    }
                } else if (hasRoot) {
                    PillButton("Ukloni sistemsku instalaciju", Icons.Rounded.DeleteOutline) {
                        state.confirm(
                            ConfirmRequest(
                                "Ukloniti sistemsku instalaciju?",
                                "Magisk modul \"Jukebox\" uklanja se pri sljedećem pokretanju boxa. Jukebox ostaje instaliran kao obična aplikacija, " +
                                    "ali pojačalo više neće moći sam spajati.",
                                "Ukloni",
                            ) {
                                state.c.appScope.launch {
                                    if (SystemTools.removeModule()) {
                                        state.confirm(
                                            ConfirmRequest("Modul će biti uklonjen", "Promjena vrijedi nakon ponovnog pokretanja boxa.", "Ponovno pokreni", danger = false) {
                                                state.c.appScope.launch { SystemTools.reboot() }
                                            },
                                        )
                                    } else {
                                        state.toast("Magisk modul nije pronađen — Jukebox je u sustav stavljen ručno")
                                    }
                                }
                            },
                        )
                    }
                }
                PillButton("Ponovno pokreni box", Icons.Rounded.PowerSettingsNew) {
                    state.confirm(
                        ConfirmRequest("Ponovno pokrenuti box?", "Glazba se prekida, Jukebox se sam otvara nakon pokretanja.", "Ponovno pokreni") {
                            state.c.appScope.launch {
                                val r = SystemTools.reboot()
                                if (!r.ok) state.toast("Ponovno pokretanje traži root")
                            }
                        },
                    )
                }
            }
        }

        item {
            SettingCard("Stapanje pjesama (crossfade)", "Koliko sekundi se kraj jedne pjesme stapa s početkom sljedeće. Pjesme s istog albuma idu jedna za drugom bez stapanja.") {
                for (sec in listOf(0, 3, 5, 8, 10, 12, 15)) {
                    Chip(if (sec == 0) "Isključeno" else "$sec s", settings.crossfadeSec == sec) {
                        store.updateSettings { it.copy(crossfadeSec = sec) }
                    }
                }
            }
        }
        item {
            SettingCard("Automatski nastavak", "Kad se red isprazni, glazba se nastavlja sličnim pjesmama (verzije \"Pjesma\").") {
                Chip("Uključeno", settings.autoContinue) { store.updateSettings { it.copy(autoContinue = true) } }
                Chip("Isključeno", !settings.autoContinue) { store.updateSettings { it.copy(autoContinue = false) } }
            }
        }
        item {
            SettingCard(
                "Nakon uključivanja",
                "Kad se box upali, glazba krene sama: nastavlja se ono što je zadnje sviralo (pjesme ili radio), " +
                    "a prvi put top hitovi. Ako je odabrano pojačalo, glazba krene tek kad se ono spoji.",
            ) {
                Chip("Glazba kreće sama", settings.playOnBoot) { store.updateSettings { it.copy(playOnBoot = true) } }
                Chip("Isključeno", !settings.playOnBoot) { store.updateSettings { it.copy(playOnBoot = false) } }
            }
        }
        item {
            SettingCard("Top hitovi — ljestvica", "Prikazuje se na početnom ekranu i u Top hitovima. YouTube nema ljestvicu za Hrvatsku, pa \"Regija\" koristi ljestvicu Srbije.") {
                for ((code, label) in hr.thestala.jukebox.data.ExYu.CHART_CHOICES) {
                    Chip(label, hr.thestala.jukebox.data.ExYu.isChartSelected(settings.chartCountry, code)) { store.updateSettings { it.copy(chartCountry = code) } }
                }
            }
        }
        item {
            SettingCard(
                "YouTube player",
                "Ako YouTube odbije player (greška 152/153), aplikacija sama isproba druge adrese. Ručno mijenjaj samo ako pjesme i dalje ne sviraju.",
            ) {
                for ((origin, label) in ORIGINS) {
                    Chip(label, settings.playerOrigin == origin) {
                        store.updateSettings { it.copy(playerOrigin = origin) }
                        state.c.player.applyOrigin(origin)
                        state.toast("Player se ponovno učitava…")
                    }
                }
            }
        }
        item {
            SettingCard("Održavanje", "Ako se nešto čudno ponaša, ovo je sigurno obrisati — favoriti i playliste ostaju.") {
                PillButton("Osvježi podatke", Icons.Rounded.Refresh) {
                    state.c.repo.clear()
                    state.toast("Privremeni podaci su obrisani")
                }
                PillButton("Zaboravi verzije pjesama", Icons.Rounded.DeleteOutline) {
                    store.clearSongVersions()
                    state.toast("Verzije \"Pjesma\" će se ponovno tražiti")
                }
                PillButton("Obriši povijest slušanja", Icons.Rounded.DeleteOutline, danger = true) {
                    state.confirm(ConfirmRequest("Obriši povijest?", "\"Nedavno slušano\" na početnom ekranu bit će prazno.", "Obriši") {
                        store.clearHistory()
                    })
                }
            }
        }
        item {
            Text(
                "Glazba se pušta preko službenog YouTube playera. Uvijek se prvo traži verzija \"Pjesma\" (studijska/radio verzija), " +
                    "a video verzija samo ako \"Pjesma\" ne postoji ili se ne može pustiti. Radio stanice dolaze s radio-browser.info.",
                style = ts(16.sp, color = JB.Text3),
                modifier = Modifier.padding(top = 4.dp, bottom = 30.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingCard(title: String, text: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(JB.PanelDark)
            .border(1.dp, JB.Line.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .padding(24.dp),
    ) {
        Text(title, style = ts(23.sp, FontWeight.Bold))
        Spacer(Modifier.height(4.dp))
        Text(text, style = ts(16.sp, color = JB.Text2))
        Spacer(Modifier.height(16.dp))
        // gumbi i izbori prelaze u novi red kad ih je previše za širinu kartice
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}
