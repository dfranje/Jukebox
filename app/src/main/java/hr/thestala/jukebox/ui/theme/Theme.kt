package hr.thestala.jukebox.ui.theme

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import hr.thestala.jukebox.R

/** Boje uzete izravno s dizajna (mockupa). */
object JB {
    val Bg = Color(0xFF080A11)
    val Panel = Color(0xFF121324)
    val PanelDark = Color(0xFF0F101D)
    val Field = Color(0xFF171930)
    val Button = Color(0xFF1A1D2C)
    val ButtonBorder = Color(0xFF262A40)
    val Line = Color(0xFF2B2B41)
    val BarBg = Color(0xFF131225)

    val Purple = Color(0xFF9347FA)
    val Blue = Color(0xFF444FFC)
    val Violet = Color(0xFF7D3DFB)
    val Accent = Color(0xFF8B5CF6)
    val AccentSoft = Color(0xFFA78BFA)
    val Link = Color(0xFF8E7CFF)
    val Cyan = Color(0xFF38C6F8)
    val Danger = Color(0xFFF0506E)
    val Gold = Color(0xFFFFC857)

    val Text = Color(0xFFF4F3FB)
    val Text2 = Color(0xFFB4B6CC)
    val Text3 = Color(0xFF7D8099)

    val Highlight = Brush.horizontalGradient(listOf(Color(0xFF282D60), Color(0xFF231C58)))
    val ActivePill = Brush.horizontalGradient(listOf(Purple, Color(0xFF5E4BFB), Blue))
    val PlayButton = Brush.linearGradient(listOf(Color(0xFFA557FF), Violet))
    val Progress = Brush.horizontalGradient(listOf(Color(0xFF8B47FA), Color(0xFF6A3AF5)))
    val HeroRing = Brush.sweepGradient(listOf(Cyan, Purple, Color(0xFF5B6BFF), Cyan))
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
    Font(R.font.inter_extrabold_italic, FontWeight.ExtraBold, FontStyle.Italic),
)

fun ts(size: TextUnit, weight: FontWeight = FontWeight.Normal, color: Color = JB.Text, italic: Boolean = false) =
    TextStyle(
        fontFamily = Inter,
        fontSize = size,
        fontWeight = weight,
        color = color,
        fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
    )

/** Širina dizajna u "dizajn pikselima" (mockup je 1672 px širok). */
const val DESIGN_WIDTH = 1672f

/**
 * Cijelo sučelje je složeno u jedinicama mockupa (1 dp = 1 px mockupa), a ovdje se
 * skalira na stvarni ekran. Zato izgleda jednako na svakom boxu, bez obzira na
 * gustoću ekrana koju box prijavljuje (TV boxovi su tu vrlo različiti).
 */
@Composable
fun JukeboxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = JB.Accent,
            background = JB.Bg,
            surface = JB.Panel,
            onPrimary = Color.White,
            onBackground = JB.Text,
            onSurface = JB.Text,
        ),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val real = LocalDensity.current
            val widthPx = with(real) { maxWidth.toPx() }
            val d = Density(density = widthPx / DESIGN_WIDTH, fontScale = 1f)
            CompositionLocalProvider(LocalDensity provides d) {
                content()
            }
        }
    }
}

val Number.dsp get() = this.toFloat().sp
