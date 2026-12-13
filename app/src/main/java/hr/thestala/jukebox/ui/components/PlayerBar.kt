package hr.thestala.jukebox.ui.components

import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hr.thestala.jukebox.player.PlaybackManager
import hr.thestala.jukebox.ui.AppState
import hr.thestala.jukebox.ui.Screen
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts
import kotlinx.coroutines.delay

/** Donja traka s dizajna: omot, naslov, kontrole, napredak, favorit, glasnoća. */
@Composable
fun PlayerBar(state: AppState, modifier: Modifier = Modifier) {
    val pm = state.c.player
    val s by pm.state.collectAsState()
    val favs by state.c.store.favorites.collectAsState()
    val radioData by state.c.store.radio.collectAsState()
    val isRadio = s.source == PlaybackManager.Source.RADIO
    val track = s.current?.track

    Box(
        modifier
            .fillMaxWidth()
            .height(113.dp)
            .background(JB.BarBg),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(JB.Line.copy(alpha = 0.7f)))

        // ---------------- omot + naslov
        Row(
            Modifier
                .offset(x = 22.dp)
                .align(Alignment.CenterStart)
                .width(560.dp)
                .tap { state.open(Screen.NowPlaying) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isRadio) {
                Artwork(s.station?.favicon, Modifier.size(96.dp), RoundedCornerShape(10.dp), Icons.Rounded.Radio)
            } else {
                Artwork(track?.thumbnail, Modifier.size(96.dp), RoundedCornerShape(10.dp))
            }
            Spacer(Modifier.width(34.dp))
            Column(Modifier.width(400.dp)) {
                val title = if (isRadio) s.station?.name ?: "Radio" else track?.title ?: "Ništa ne svira"
                val sub = if (isRadio) (s.radioTitle ?: s.station?.tags?.split(',')?.take(3)?.joinToString(", ") ?: "Radio uživo")
                else track?.artistText ?: "Dodirni pjesmu da počne"
                Text(title, style = ts(24.sp, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(sub, style = ts(19.sp, color = JB.Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        // ---------------- kontrole (središte gumba za play je na x = 833 kao na dizajnu)
        Row(
            Modifier.offset(x = 600.dp, y = 21.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CtrlIcon(Icons.Rounded.Shuffle, active = s.shuffle, enabled = !isRadio, size = 32.dp) { pm.toggleShuffle() }
            Spacer(Modifier.width(48.dp))
            CtrlIcon(Icons.Rounded.SkipPrevious, enabled = !isRadio, size = 40.dp) { pm.previous() }
            Spacer(Modifier.width(52.dp))
            Box(
                Modifier
                    .size(66.dp)
                    .shadow(18.dp, CircleShape, ambientColor = JB.Purple, spotColor = JB.Purple)
                    .clip(CircleShape)
                    .background(JB.PlayButton)
                    .tap { if (!pm.togglePlay()) state.toast("Red je prazan — odaberi pjesmu") },
                contentAlignment = Alignment.Center,
            ) {
                if (s.isLoading && s.isPlaying) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
                } else {
                    Icon(
                        if (s.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        null,
                        tint = Color.White,
                        modifier = Modifier.size(38.dp),
                    )
                }
            }
            Spacer(Modifier.width(52.dp))
            CtrlIcon(Icons.Rounded.SkipNext, size = 40.dp) { pm.next() }
            Spacer(Modifier.width(48.dp))
            CtrlIcon(
                if (s.repeat == PlaybackManager.Repeat.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                active = s.repeat != PlaybackManager.Repeat.OFF,
                enabled = !isRadio,
                size = 32.dp,
            ) { pm.cycleRepeat() }
        }

        // ---------------- napredak
        if (isRadio) {
            Row(Modifier.offset(x = 1180.dp, y = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(if (s.isPlaying) Color(0xFFEF4444) else JB.Text3))
                Spacer(Modifier.width(8.dp))
                Text(if (s.isPlaying) "UŽIVO" else "ZAUSTAVLJENO", style = ts(16.sp, FontWeight.Bold, JB.Text2))
            }
        } else {
            Text(
                "${formatTime(s.position)} / ${formatTime(s.duration)}",
                style = ts(17.sp, color = JB.Text2),
                modifier = Modifier.offset(x = 1185.dp, y = 56.dp).width(100.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
            )
            SeekBar(
                fraction = if (s.duration > 0) (s.position / s.duration).toFloat() else 0f,
                modifier = Modifier.offset(x = 385.dp, y = 76.dp).width(900.dp).height(28.dp),
            ) { pm.seekFraction(it) }
        }

        // ---------------- tekst pjesme: gumb se pojavi tek kad je tekst pronađen (pjesma se ne prekida)
        val lyrics by state.c.lyricsSvc.lyrics.collectAsState()
        val hasLyrics = !isRadio && track != null && lyrics?.key == track.videoId
        AnimatedVisibility(
            visible = hasLyrics,
            enter = fadeIn() + scaleIn(initialScale = 0.6f),
            exit = fadeOut(),
            modifier = Modifier.offset(x = 1298.dp, y = 33.dp),
        ) {
            // spojen tablet: tekst se otvara samo na tabletu, a isti gumb ga tamo i zatvara
            val open by state.c.lyricsSvc.open.collectAsState()
            val onTablet by state.c.lyricsSvc.onlyOnTablet.collectAsState()
            val shownOnTablet = open && onTablet
            Box(
                Modifier.clip(CircleShape).background(if (shownOnTablet) JB.Cyan.copy(alpha = 0.22f) else Color.Transparent),
            ) {
                CtrlIcon(Icons.Rounded.Lyrics, active = true, size = 32.dp, activeColor = JB.Cyan) {
                    if (shownOnTablet) {
                        state.lyricsOpen = false
                        state.toast("Tekst pjesme zatvoren na tabletu")
                    } else {
                        state.lyricsOpen = true
                        if (state.lyricsOnTablet) state.toast("Tekst pjesme je na tabletu")
                    }
                }
            }
        }

        // ---------------- favorit + glasnoća
        val isFav = if (isRadio) radioData.favorites.any { it.uuid == s.station?.uuid } else favs.any { it.videoId == track?.videoId }
        Box(Modifier.offset(x = 1361.dp, y = 33.dp)) {
            CtrlIcon(
                if (isRadio) (if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder)
                else (if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder),
                active = isFav,
                size = 34.dp,
                activeColor = if (isRadio) JB.Gold else Color(0xFFFF5C8A),
            ) {
                if (isRadio) s.station?.let { state.c.store.toggleRadioFavorite(it) }
                else track?.let { state.c.store.toggleFavorite(it) }
            }
        }
        VolumeControl(Modifier.offset(x = 1429.dp, y = 33.dp))
    }
}

@Composable
private fun CtrlIcon(
    icon: ImageVector,
    active: Boolean = false,
    enabled: Boolean = true,
    size: Dp = 36.dp,
    activeColor: Color = JB.AccentSoft,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(48.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(CircleShape)
            .tap(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = if (active) activeColor else JB.Text, modifier = Modifier.size(size))
    }
}

@Composable
fun SeekBar(fraction: Float, modifier: Modifier = Modifier, barHeight: Dp = 5.dp, onSeek: (Float) -> Unit) {
    var width by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val f = (dragging ?: fraction).coerceIn(0f, 1f)
    Box(
        modifier
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { o -> onSeek((o.x / width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragging = (o.x / width).coerceIn(0f, 1f) },
                    onDragEnd = { dragging?.let(onSeek); dragging = null },
                    onDragCancel = { dragging = null },
                ) { change, _ -> dragging = (change.position.x / width).coerceIn(0f, 1f) }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(barHeight).clip(CircleShape).background(Color(0xFF272941)))
        Box(Modifier.fillMaxWidth(f).height(barHeight).clip(CircleShape).background(JB.Progress))
        if (dragging != null) {
            Box(Modifier.fillMaxWidth(f).height(barHeight), contentAlignment = Alignment.CenterEnd) {
                Box(Modifier.size(18.dp).clip(CircleShape).background(Color.White))
            }
        }
    }
}

/** Glasnoća = sistemska glasnoća glazbe na boxu (radi i s daljinskim). */
@Composable
private fun VolumeControl(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val am = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var vol by remember { mutableFloatStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()) }
    var beforeMute by remember { mutableFloatStateOf(0.5f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1500)
            vol = am.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()
        }
    }
    fun set(v: Float) {
        vol = v.coerceIn(0f, 1f)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, (vol * max).toInt(), 0)
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        CtrlIcon(if (vol <= 0.001f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp, size = 32.dp) {
            if (vol > 0.001f) { beforeMute = vol; set(0f) } else set(beforeMute.coerceAtLeast(0.2f))
        }
        Spacer(Modifier.width(13.dp))
        var w by remember { mutableFloatStateOf(1f) }
        Box(
            Modifier
                .width(160.dp)
                .height(40.dp)
                .onSizeChanged { w = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) { detectTapGestures { o -> set(o.x / w) } }
                .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> set(change.position.x / w) } },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color(0xFF272941)))
            Box(Modifier.fillMaxWidth(vol).height(6.dp).clip(CircleShape).background(JB.Progress))
            Box(Modifier.fillMaxWidth(vol.coerceAtLeast(0.08f)).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
                Box(
                    Modifier
                        .size(24.dp)
                        .shadow(8.dp, CircleShape, spotColor = JB.Purple)
                        .clip(CircleShape)
                        .background(JB.PlayButton)
                        .border(2.dp, Color(0x55FFFFFF), CircleShape),
                )
            }
        }
    }
}
