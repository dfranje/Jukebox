package hr.thestala.jukebox.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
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
import hr.thestala.jukebox.player.KaraokeService
import hr.thestala.jukebox.player.PlaybackManager
import hr.thestala.jukebox.shared.KaraokeLyricsView
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.ConfirmRequest
import hr.thestala.jukebox.ui.PlayerHost
import hr.thestala.jukebox.ui.components.Artwork
import hr.thestala.jukebox.ui.components.Chip
import hr.thestala.jukebox.ui.components.PillButton
import hr.thestala.jukebox.ui.components.SeekBar
import hr.thestala.jukebox.ui.components.formatTime
import hr.thestala.jukebox.ui.components.tap
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts
import java.util.Locale

/**
 * Karaoke preko cijelog ekrana: tekst (s vremenskim oznakama, trenutni red se puni bojom)
 * ili karaoke video, prekidač s vokalom / bez vokala, pomak teksta i osnovne kontrole.
 * [video] = prikazuje se video (WebView playera je tada ovdje, a ne skriven iza sučelja).
 */
@Composable
fun KaraokeOverlay(state: AppState, video: Boolean) {
    val pm = state.c.player
    val ks = state.c.karaoke
    val s by pm.state.collectAsState()
    val queue by pm.queue.collectAsState()
    val lyrics by ks.lyrics.collectAsState()
    val loadingLyrics by ks.loading.collectAsState()
    val offsets by state.c.store.lyricsOffsets.collectAsState()
    val tablets by state.c.display.clientCount.collectAsState()
    val cur = s.current
    val yt = s.source == PlaybackManager.Source.YOUTUBE && cur != null
    val view = if (yt) ks.effectiveView(s, hasLyrics = lyrics != null || loadingLyrics) else KaraokeService.LYRICS
    val offset = cur?.playTrack?.videoId?.let { offsets[it] } ?: 0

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
                    Icon(Icons.Rounded.Mic, null, tint = Color.White, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("KARAOKE", style = ts(19.sp, FontWeight.ExtraBold))
                }
                Spacer(Modifier.width(20.dp))
                if (yt) {
                    Artwork(cur?.track?.thumbnail, Modifier.size(64.dp), RoundedCornerShape(10.dp))
                    Spacer(Modifier.width(16.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        if (yt) cur!!.track.title else "Odaberi pjesmu za karaoke",
                        style = ts(28.sp, FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val status = when {
                        !yt -> "Dodirni \"Dodaj pjesmu\" i odaberi pjesmu — svirat će bez vokala"
                        s.searchingKaraoke -> "Tražim karaoke verziju…"
                        cur!!.karaokeTrack != null -> "${cur.track.artistText}  •  bez vokala (matrica)"
                        s.vocals -> "${cur.track.artistText}  •  original s vokalom"
                        else -> "${cur.track.artistText}  •  nema matrice — svira original"
                    }
                    Text(status, style = ts(18.sp, color = JB.Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(16.dp))
                Chip("Bez vokala", selected = !s.vocals) { pm.setVocals(false) }
                Spacer(Modifier.width(10.dp))
                Chip("S vokalom", selected = s.vocals) { pm.setVocals(true) }
                Spacer(Modifier.width(24.dp))
                IconChip(Icons.Rounded.FormatAlignCenter, "Tekst", view == KaraokeService.LYRICS) { pm.setKaraokeView(KaraokeService.LYRICS) }
                Spacer(Modifier.width(10.dp))
                IconChip(Icons.Rounded.Movie, "Video", view == KaraokeService.VIDEO) { pm.setKaraokeView(KaraokeService.VIDEO) }
                Spacer(Modifier.width(24.dp))
                Box(
                    Modifier.size(56.dp).clip(CircleShape).background(JB.Button).border(1.dp, JB.ButtonBorder, CircleShape)
                        .tap { state.karaokeOpen = false },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, null, tint = JB.Text, modifier = Modifier.size(30.dp))
                }
            }

            // ---------------------------------------------------------- sredina
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                when {
                    !yt -> EmptyKaraoke(state)
                    video -> {
                        Box(Modifier.fillMaxHeight().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(Color.Black)) {
                            PlayerHost(state, Modifier.fillMaxSize())
                            // dodir na video ne smije pauzirati YouTube player
                            Box(
                                Modifier.fillMaxSize().clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {},
                            )
                        }
                    }
                    lyrics != null -> KaraokeLyricsView(
                        synced = lyrics!!.synced,
                        plain = lyrics!!.plain,
                        positionMs = { ks.lyricsPositionMs() },
                        durationMs = (s.duration * 1000).toLong(),
                        modifier = Modifier.fillMaxSize(),
                        fontSize = 58.sp,
                    )
                    loadingLyrics || s.searchingKaraoke -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = JB.AccentSoft, modifier = Modifier.size(54.dp))
                        Spacer(Modifier.height(18.dp))
                        Text("Tražim tekst pjesme…", style = ts(24.sp, color = JB.Text2))
                    }
                    else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Za ovu pjesmu nema teksta", style = ts(34.sp, FontWeight.Bold))
                        Spacer(Modifier.height(10.dp))
                        Text("Karaoke video obično ima tekst u slici.", style = ts(22.sp, color = JB.Text2))
                        Spacer(Modifier.height(24.dp))
                        PillButton("Prikaži video", Icons.Rounded.Movie, primary = true, height = 60.dp) {
                            pm.setKaraokeView(KaraokeService.VIDEO)
                        }
                    }
                }
                if (yt && !video && lyrics != null) {
                    Text(
                        (if (lyrics!!.hasSynced) "" else "tekst bez vremenskih oznaka  •  ") + "izvor: ${lyrics!!.source}",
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
                            if (nxt != null) "Sljedeće:  ${nxt.title} — ${nxt.artistText}" else "Red je prazan — dodaj sljedeću pjesmu",
                            style = ts(17.sp, color = JB.Text2),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (yt) Text("${formatTime(s.position)} / ${formatTime(s.duration)}", style = ts(17.sp, color = JB.Text2))
                    }
                    Spacer(Modifier.height(8.dp))
                    SeekBar(
                        fraction = if (s.duration > 0) (s.position / s.duration).toFloat() else 0f,
                        modifier = Modifier.fillMaxWidth().height(26.dp),
                    ) { pm.seekFraction(it) }
                }
                Spacer(Modifier.width(24.dp))
                if (yt && view == KaraokeService.LYRICS && lyrics?.hasSynced == true) {
                    // tekst žuri / kasni (pamti se za ovu verziju pjesme)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Tekst", style = ts(14.sp, color = JB.Text3))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SmallRound(Icons.Rounded.Remove) { ks.adjustOffset(-250) }
                            Text(
                                String.format(Locale.US, "%+.2f s", offset / 1000.0),
                                style = ts(17.sp, FontWeight.SemiBold),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(min = 86.dp),
                            )
                            SmallRound(Icons.Rounded.Add) { ks.adjustOffset(250) }
                        }
                    }
                    Spacer(Modifier.width(20.dp))
                }
                if (tablets > 0) {
                    Icon(Icons.Rounded.Tablet, null, tint = JB.Cyan, modifier = Modifier.size(28.dp))
                    Text(" $tablets", style = ts(17.sp, FontWeight.Bold, JB.Cyan))
                    Spacer(Modifier.width(18.dp))
                }
                PillButton("Dodaj pjesmu", Icons.Rounded.Search, height = 60.dp) {
                    state.karaokeOpen = false
                    state.startSearch()
                }
                Spacer(Modifier.width(12.dp))
                PillButton("Završi karaoke", Icons.Rounded.MicOff, danger = true, height = 60.dp) {
                    state.confirm(
                        ConfirmRequest(
                            "Završiti karaoke?",
                            "Glazba nastavlja normalno, s vokalom.",
                            "Završi",
                            danger = false,
                        ) {
                            pm.setKaraoke(false)
                            state.karaokeOpen = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyKaraoke(state: AppState) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Rounded.Mic, null, tint = JB.AccentSoft, modifier = Modifier.size(96.dp))
        Spacer(Modifier.height(18.dp))
        Text("Karaoke je uključen", style = ts(40.sp, FontWeight.ExtraBold))
        Spacer(Modifier.height(10.dp))
        Text(
            "Svaka pjesma svira bez vokala (karaoke verzija s YouTubea), a tekst ide ovdje i na tabletu.",
            style = ts(22.sp, color = JB.Text2),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        PillButton("Odaberi pjesmu", Icons.Rounded.Search, primary = true, height = 64.dp) {
            state.karaokeOpen = false
            state.startSearch()
        }
    }
}

@Composable
private fun IconChip(icon: ImageVector, text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier
            .height(44.dp)
            .clip(shape)
            .then(if (selected) Modifier.background(JB.ActivePill) else Modifier.background(JB.Button).border(1.dp, JB.ButtonBorder, shape))
            .tap(onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (selected) Color.White else JB.Text2, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = ts(16.sp, FontWeight.SemiBold, if (selected) Color.White else JB.Text2))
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
