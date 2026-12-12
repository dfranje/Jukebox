package hr.thestala.jukebox.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Tablet
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hr.thestala.jukebox.player.PlaybackManager
import hr.thestala.jukebox.shared.KaraokeLyricsView
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.components.Artwork
import hr.thestala.jukebox.ui.components.PillButton
import hr.thestala.jukebox.ui.components.SeekBar
import hr.thestala.jukebox.ui.components.formatTime
import hr.thestala.jukebox.ui.components.tap
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts
import java.util.Locale

/**
 * Tekst pjesme preko cijelog ekrana. Pjesma svira dalje bez prekida; tekst s vremenskim
 * oznakama ide u ritmu (trenutni red se puni bojom), a običan tekst se polako pomiče.
 * Kad krene sljedeća pjesma, ekran ostaje otvoren i prikaže njezin tekst (ako ga ima).
 */
@Composable
fun LyricsOverlay(state: AppState) {
    val pm = state.c.player
    val ls = state.c.lyricsSvc
    val s by pm.state.collectAsState()
    val queue by pm.queue.collectAsState()
    val lyrics by ls.lyrics.collectAsState()
    val loading by ls.loading.collectAsState()
    val offsets by state.c.store.lyricsOffsets.collectAsState()
    val tablets by state.c.display.clientCount.collectAsState()
    val song = s.current?.track?.takeIf { s.source == PlaybackManager.Source.YOUTUBE }
    val offset = song?.videoId?.let { offsets[it] } ?: 0
    val lyr = lyrics?.takeIf { it.key == song?.videoId }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF07070F), Color(0xFF140B2E), Color(0xFF07070F))))
            // dodiri ne smiju proći do sučelja ispod
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 20.dp)) {
            // ---------------------------------------------------------- gore
            Row(Modifier.fillMaxWidth().height(88.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(JB.ActivePill).padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Lyrics, null, tint = Color.White, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("TEKST", style = ts(19.sp, FontWeight.ExtraBold))
                }
                Spacer(Modifier.width(20.dp))
                if (song != null) {
                    Artwork(song.thumbnail, Modifier.size(64.dp), RoundedCornerShape(10.dp))
                    Spacer(Modifier.width(16.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        song?.title ?: "Ništa ne svira",
                        style = ts(28.sp, FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (song != null) {
                        Text(song.artistText, style = ts(18.sp, color = JB.Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.width(24.dp))
                Box(
                    Modifier.size(56.dp).clip(CircleShape).background(JB.Button).border(1.dp, JB.ButtonBorder, CircleShape)
                        .tap { state.lyricsOpen = false },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, null, tint = JB.Text, modifier = Modifier.size(30.dp))
                }
            }

            // ---------------------------------------------------------- sredina
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                when {
                    song == null -> Message("Ništa ne svira", "Tekst se prikazuje za pjesme s YouTubea.")
                    lyr != null -> KaraokeLyricsView(
                        synced = lyr.synced,
                        plain = lyr.plain,
                        positionMs = { ls.lyricsPositionMs() },
                        durationMs = (s.duration * 1000).toLong(),
                        modifier = Modifier.fillMaxSize(),
                        fontSize = 58.sp,
                    )
                    loading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = JB.AccentSoft, modifier = Modifier.size(54.dp))
                        Spacer(Modifier.height(18.dp))
                        Text("Tražim tekst pjesme…", style = ts(24.sp, color = JB.Text2))
                    }
                    else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Artwork(song.thumbnail, Modifier.size(220.dp), RoundedCornerShape(18.dp))
                        Spacer(Modifier.height(24.dp))
                        Message("Za ovu pjesmu nema teksta", "Tekst će se prikazati čim krene pjesma koja ga ima.")
                    }
                }
                if (lyr != null) {
                    Text(
                        (if (lyr.hasSynced) "" else "tekst bez vremenskih oznaka  •  ") + "izvor: ${lyr.source}",
                        style = ts(14.sp, color = JB.Text3),
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                }
            }

            // ---------------------------------------------------------- dolje
            Row(Modifier.fillMaxWidth().height(96.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(72.dp).clip(CircleShape).background(JB.PlayButton).tap { pm.togglePlay() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (s.isLoading && s.isPlaying) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
                    } else {
                        Icon(if (s.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(42.dp))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Box(
                    Modifier.size(60.dp).clip(CircleShape).background(JB.Button).border(1.dp, JB.ButtonBorder, CircleShape).tap { pm.next() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.SkipNext, null, tint = JB.Text, modifier = Modifier.size(34.dp))
                }
                Spacer(Modifier.width(24.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val nxt = queue.firstOrNull()?.track
                        Text(
                            if (nxt != null) "Sljedeće:  ${nxt.title} — ${nxt.artistText}" else "Red je prazan",
                            style = ts(17.sp, color = JB.Text2),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (song != null) Text("${formatTime(s.position)} / ${formatTime(s.duration)}", style = ts(17.sp, color = JB.Text2))
                    }
                    Spacer(Modifier.height(8.dp))
                    SeekBar(
                        fraction = if (s.duration > 0) (s.position / s.duration).toFloat() else 0f,
                        modifier = Modifier.fillMaxWidth().height(26.dp),
                    ) { pm.seekFraction(it) }
                }
                Spacer(Modifier.width(24.dp))
                if (lyr?.hasSynced == true) {
                    // tekst žuri / kasni (pamti se za ovu pjesmu)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Tekst", style = ts(14.sp, color = JB.Text3))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SmallRound(Icons.Rounded.Remove) { ls.adjustOffset(-250) }
                            Text(
                                String.format(Locale.US, "%+.2f s", offset / 1000.0),
                                style = ts(17.sp, FontWeight.SemiBold),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(min = 86.dp),
                            )
                            SmallRound(Icons.Rounded.Add) { ls.adjustOffset(250) }
                        }
                    }
                    Spacer(Modifier.width(20.dp))
                }
                if (tablets > 0) {
                    Icon(Icons.Rounded.Tablet, null, tint = JB.Cyan, modifier = Modifier.size(28.dp))
                    Text(" $tablets", style = ts(17.sp, FontWeight.Bold, JB.Cyan))
                    Spacer(Modifier.width(18.dp))
                }
                PillButton("Zatvori", Icons.Rounded.Close, height = 60.dp) { state.lyricsOpen = false }
            }
        }
    }
}

@Composable
private fun Message(title: String, sub: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = ts(34.sp, FontWeight.Bold), textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(sub, style = ts(22.sp, color = JB.Text2), textAlign = TextAlign.Center)
    }
}

@Composable
private fun SmallRound(icon: ImageVector, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(JB.Button).border(1.dp, JB.ButtonBorder, CircleShape).tap(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = JB.Text, modifier = Modifier.size(24.dp))
    }
}
