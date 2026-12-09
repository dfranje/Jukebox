package hr.thestala.jukebox.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import hr.thestala.jukebox.core.model.Track
import hr.thestala.jukebox.core.model.TrackKind
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts

// ---------------------------------------------------------------------------
// dodir s blagim "utiskivanjem" (ekran na dodir — treba jasna povratna informacija)
// ---------------------------------------------------------------------------
@Composable
fun Modifier.tap(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    return this
        .scale(if (pressed) 0.97f else 1f)
        .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
}

// ---------------------------------------------------------------------------
// slike
// ---------------------------------------------------------------------------
private fun needsLetterboxZoom(url: String) =
    url.contains("i.ytimg.com") && !url.contains("sqp=") &&
        (url.contains("hqdefault") || url.contains("sddefault") || url.endsWith("/0.jpg"))

@Composable
fun Artwork(
    url: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    icon: ImageVector = Icons.Rounded.MusicNote,
    fit: Boolean = false,
) {
    Box(modifier.clip(shape).background(JB.Field)) {
        if (url.isNullOrBlank()) {
            Placeholder(icon)
        } else {
            SubcomposeAsyncImage(
                model = url,
                contentDescription = null,
                contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (fit) Modifier.background(Color(0xFF1B1C33)).padding(8.dp) else Modifier)
                    // YouTube 4:3 sličice imaju crne trake — malo ih povećaj
                    .then(if (needsLetterboxZoom(url)) Modifier.scale(1.34f) else Modifier),
                loading = { Placeholder(icon, dim = true) },
                error = { Placeholder(icon) },
            )
        }
    }
}

@Composable
private fun Placeholder(icon: ImageVector, dim: Boolean = false) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFF2A2357), Color(0xFF15142B)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = JB.Text3.copy(alpha = if (dim) 0.4f else 0.8f), modifier = Modifier.fillMaxSize(0.38f))
    }
}

@Composable
fun ResImage(res: Int, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop) {
    Image(painterResource(res), null, modifier = modifier, contentScale = scale)
}

// ---------------------------------------------------------------------------
// tekst / zaglavlja
// ---------------------------------------------------------------------------
@Composable
fun SectionHeader(title: String, action: String? = null, modifier: Modifier = Modifier, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = ts(27.sp, FontWeight.Bold), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (action != null) {
            Row(Modifier.tap(onClick = onAction).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$action  →", style = ts(19.sp, FontWeight.SemiBold, JB.Link))
            }
        }
    }
}

@Composable
fun KindBadge(kind: TrackKind, modifier: Modifier = Modifier) {
    if (kind != TrackKind.VIDEO) return
    Box(
        modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0x33F59E0B))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text("VIDEO", style = ts(11.sp, FontWeight.Bold, Color(0xFFFBBF24)))
    }
}

fun formatTime(sec: Double): String {
    if (sec.isNaN() || sec < 0) return "0:00"
    val s = sec.toInt()
    val h = s / 3600
    val m = (s % 3600) / 60
    val r = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%d:%02d".format(m, r)
}

// ---------------------------------------------------------------------------
// redak pjesme
// ---------------------------------------------------------------------------
@Composable
fun TrackRow(
    track: Track,
    modifier: Modifier = Modifier,
    index: Int? = null,
    highlighted: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(76.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(if (highlighted) Modifier.background(JB.Highlight) else Modifier)
            .tap(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index != null) {
            Text(
                "$index",
                style = ts(16.sp, FontWeight.SemiBold, JB.Text3),
                modifier = Modifier.width(38.dp),
                maxLines = 1,
            )
        }
        Artwork(track.thumbnail, Modifier.size(56.dp), RoundedCornerShape(8.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    track.title,
                    style = ts(19.sp, FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                KindBadge(track.kind)
            }
            Spacer(Modifier.height(3.dp))
            Text(
                listOfNotNull(track.artistText.ifBlank { null }, track.album?.name).joinToString(" • "),
                style = ts(16.sp, color = JB.Text2),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        track.durationSec?.let {
            Text(formatTime(it.toDouble()), style = ts(16.sp, color = JB.Text3), modifier = Modifier.padding(start = 12.dp))
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

// ---------------------------------------------------------------------------
// kartica (album / playlista / izvođač / pjesma) u stilu "Top Hits" s dizajna
// ---------------------------------------------------------------------------
@Composable
fun MediaCard(
    title: String,
    subtitle: String?,
    image: String?,
    modifier: Modifier = Modifier,
    width: Dp? = 165.dp,
    imageHeight: Dp = 130.dp,
    circle: Boolean = false,
    icon: ImageVector = Icons.Rounded.MusicNote,
    badge: @Composable (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .then(if (width != null) Modifier.width(width) else Modifier)
            .clip(RoundedCornerShape(12.dp))
            .background(JB.PanelDark)
            .border(1.dp, JB.Line.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .tap(onClick = onClick),
    ) {
        Box {
            if (circle) {
                Box(Modifier.fillMaxWidth().height(imageHeight).padding(14.dp), contentAlignment = Alignment.Center) {
                    Artwork(image, Modifier.size(imageHeight - 28.dp), CircleShape, icon)
                }
            } else {
                Artwork(image, Modifier.fillMaxWidth().height(imageHeight), RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp), icon)
            }
            if (badge != null) Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) { badge() }
        }
        Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
            Text(
                title,
                style = ts(17.sp, FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (circle) androidx.compose.ui.text.style.TextAlign.Center else null,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                subtitle ?: "",
                style = ts(14.sp, color = JB.Text2),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (circle) androidx.compose.ui.text.style.TextAlign.Center else null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// gumbi
// ---------------------------------------------------------------------------
@Composable
fun PillButton(
    text: String,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    danger: Boolean = false,
    height: Dp = 52.dp,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(height / 2)
    Row(
        modifier
            .height(height)
            .clip(shape)
            .then(
                when {
                    primary -> Modifier.background(JB.ActivePill)
                    danger -> Modifier.background(JB.Danger.copy(alpha = 0.18f)).border(1.dp, JB.Danger.copy(alpha = 0.5f), shape)
                    else -> Modifier.background(JB.Button).border(1.dp, JB.ButtonBorder, shape)
                },
            )
            .tap(onClick = onClick)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (danger) JB.Danger else Color.White, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = ts(17.sp, FontWeight.SemiBold, if (danger) JB.Danger else JB.Text), maxLines = 1)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier
            .height(44.dp)
            .clip(shape)
            .then(if (selected) Modifier.background(JB.ActivePill) else Modifier.background(JB.Button).border(1.dp, JB.ButtonBorder, shape))
            .tap(onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = ts(16.sp, FontWeight.SemiBold, if (selected) Color.White else JB.Text2))
    }
}

// ---------------------------------------------------------------------------
// stanja učitavanja
// ---------------------------------------------------------------------------
@Composable
fun Loading(modifier: Modifier = Modifier, text: String = "Učitavam…") {
    Column(modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = JB.Accent, strokeWidth = 4.dp, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(16.dp))
        Text(text, style = ts(18.sp, color = JB.Text2))
    }
}

@Composable
fun Message(text: String, modifier: Modifier = Modifier, retry: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = ts(19.sp, color = JB.Text2), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (retry != null) {
            Spacer(Modifier.height(18.dp))
            PillButton("Pokušaj ponovno", Icons.Rounded.Refresh, onClick = retry)
        }
    }
}

/** Animirane trake ekvilajzera (oznaka pjesme koja svira). */
@Composable
fun EqBars(playing: Boolean, modifier: Modifier = Modifier, color: Color = JB.AccentSoft) {
    val tr = rememberInfiniteTransition(label = "eq")
    val heights = (0 until 5).map { i ->
        tr.animateFloat(
            initialValue = 0.25f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(380 + i * 90), RepeatMode.Reverse),
            label = "b$i",
        )
    }
    val fixed = listOf(0.45f, 0.8f, 1f, 0.7f, 0.4f)
    Row(modifier.size(30.dp, 28.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 5) {
            val h = if (playing) heights[i].value else fixed[i]
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight(h)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color),
            )
        }
    }
}
