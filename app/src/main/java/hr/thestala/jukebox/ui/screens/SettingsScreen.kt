package hr.thestala.jukebox.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hr.thestala.jukebox.BuildConfig
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.ConfirmRequest
import hr.thestala.jukebox.ui.components.Chip
import hr.thestala.jukebox.ui.components.PillButton
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts

private val ORIGINS = listOf(
    "" to "Adresa aplikacije (zadano)",
    "https://www.youtube-nocookie.com" to "youtube-nocookie.com",
    "https://localhost" to "localhost",
)

@Composable
fun SettingsScreen(state: AppState) {
    val store = state.c.store
    val settings by store.settings.collectAsState()

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { PageTitle(state, "Postavke", "Jukebox ${BuildConfig.VERSION_NAME}") }

        item {
            SettingCard("Stapanje pjesama (crossfade)", "Koliko sekundi se kraj jedne pjesme stapa s početkom sljedeće.") {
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
            SettingCard("Top hitovi — država", "Ljestvica koja se prikazuje na početnom ekranu i u Top hitovima.") {
                for ((code, label) in listOf("HR" to "Hrvatska", "ZZ" to "Svijet", "US" to "SAD", "GB" to "UK", "DE" to "Njemačka", "RS" to "Srbija", "BA" to "BiH", "SI" to "Slovenija")) {
                    Chip(label, settings.chartCountry == code) { store.updateSettings { it.copy(chartCountry = code) } }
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
                Chip(if (state.showPlayer) "Sakrij player" else "Prikaži player", state.showPlayer) {
                    state.showPlayer = !state.showPlayer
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
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}
