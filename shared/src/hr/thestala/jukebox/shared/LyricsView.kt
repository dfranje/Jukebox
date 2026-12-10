package hr.thestala.jukebox.shared

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Boje karaoke teksta (box i tablet koriste iste). */
object KaraokeColors {
    val Sung = Color(0xFF22D3EE)
    val Text = Color(0xFFFFFFFF)
    val Next = Color(0xDDFFFFFF)
    val Dim = Color(0x66FFFFFF)
}

/**
 * Karaoke tekst. Sa vremenskim oznakama: trenutni red je velik i "puni se" bojom
 * kako pjesma ide, sljedeći je jasno vidljiv, ostali prigušeni; popis se sam pomiče.
 * Bez oznaka: cijeli tekst se polako pomiče prema trajanju pjesme.
 *
 * [positionMs] se poziva često (oko 12 puta u sekundi) i treba vratiti trenutnu poziciju pjesme.
 */
@Composable
fun KaraokeLyricsView(
    synced: List<LyricLine>,
    plain: String?,
    positionMs: () -> Long,
    durationMs: Long,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 54.sp,
    lineGap: Dp = 18.dp,
) {
    if (synced.isNotEmpty()) SyncedLyrics(synced, positionMs, modifier, fontSize, lineGap)
    else if (!plain.isNullOrBlank()) PlainLyrics(plain, positionMs, durationMs, modifier, fontSize)
}

@Composable
private fun SyncedLyrics(
    lines: List<LyricLine>,
    positionMs: () -> Long,
    modifier: Modifier,
    fontSize: TextUnit,
    lineGap: Dp,
) {
    val pos by rememberUpdatedState(positionMs)
    var idx by remember(lines) { mutableIntStateOf(-1) }
    var frac by remember(lines) { mutableFloatStateOf(0f) }
    LaunchedEffect(lines) {
        while (true) {
            val p = pos()
            val i = Lrc.indexAt(lines, p)
            idx = i
            frac = if (i >= 0) {
                val start = lines[i].ms
                val end = lines.getOrNull(i + 1)?.ms ?: (start + 5000)
                ((p - start).toFloat() / (end - start).coerceAtLeast(1)).coerceIn(0f, 1f)
            } else 0f
            delay(80)
        }
    }
    BoxWithConstraints(modifier) {
        val h = maxHeight
        val state = rememberLazyListState()
        LaunchedEffect(idx) {
            runCatching { state.animateScrollToItem(idx.coerceAtLeast(0)) }
        }
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = h * 0.30f, bottom = h * 0.60f),
            horizontalAlignment = Alignment.CenterHorizontally,
            userScrollEnabled = false,
        ) {
            itemsIndexed(lines) { i, line ->
                val text = line.text.ifBlank { "♪  ♪  ♪" }
                val current = i == idx
                val color = when {
                    current -> KaraokeColors.Text
                    i == idx + 1 -> KaraokeColors.Next
                    else -> KaraokeColors.Dim
                }
                val size = if (current) fontSize else fontSize * 0.78f
                if (current && line.text.isNotBlank()) {
                    val n = (text.length * frac).toInt().coerceIn(0, text.length)
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = KaraokeColors.Sung)) { append(text.substring(0, n)) }
                            append(text.substring(n))
                        },
                        color = KaraokeColors.Text,
                        fontSize = size,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = size * 1.18f,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = lineGap / 2, horizontal = 24.dp),
                    )
                } else {
                    Text(
                        text,
                        color = color,
                        fontSize = size,
                        fontWeight = if (i == idx + 1) FontWeight.Bold else FontWeight.SemiBold,
                        lineHeight = size * 1.18f,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = lineGap / 2, horizontal = 24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlainLyrics(
    plain: String,
    positionMs: () -> Long,
    durationMs: Long,
    modifier: Modifier,
    fontSize: TextUnit,
) {
    val pos by rememberUpdatedState(positionMs)
    val scroll = rememberScrollState()
    var lastTarget by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(plain, durationMs) {
        while (true) {
            if (durationMs > 0 && scroll.maxValue > 0) {
                // prvih ~8 % i zadnjih ~8 % pjesme obično nema teksta
                val f = ((pos().toFloat() / durationMs - 0.08f) / 0.84f).coerceIn(0f, 1f)
                val target = (scroll.maxValue * f).toLong()
                if (target != lastTarget) {
                    lastTarget = target
                    runCatching { scroll.animateScrollTo(target.toInt()) }
                }
            }
            delay(1000)
        }
    }
    val size = fontSize * 0.62f
    BoxWithConstraints(modifier) {
        val pad = with(LocalDensity.current) { (constraints.maxHeight * 0.35f).toDp() }
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(pad))
            Text(
                plain.trim(),
                color = KaraokeColors.Text,
                fontSize = size,
                fontWeight = FontWeight.SemiBold,
                lineHeight = size * 1.45f,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(pad))
        }
    }
}
