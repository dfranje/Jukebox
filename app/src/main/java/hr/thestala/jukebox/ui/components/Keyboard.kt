package hr.thestala.jukebox.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hr.thestala.jukebox.ui.theme.JB
import hr.thestala.jukebox.ui.theme.ts
import kotlinx.coroutines.delay

private val ROWS = listOf(
    "1234567890",
    "qwertzuiopšđ",
    "asdfghjklčćž",
    "yxcvbnm,.-'",
)

/**
 * Ekranska tipkovnica (hrvatski raspored). Ne oslanja se na tipkovnicu Android boxa,
 * koja je na TV boxovima često namijenjena daljinskom upravljaču.
 */
@Composable
fun JukeboxKeyboard(
    value: String,
    onChange: (String) -> Unit,
    onDone: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
    doneLabel: String = "Traži",
    suggestions: List<String> = emptyList(),
    onSuggestion: (String) -> Unit = {},
) {
    var shift by remember { mutableStateOf(false) }
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)

    fun type(ch: String) {
        change(current + if (shift) ch.uppercase() else ch)
        shift = false
    }

    Column(
        modifier
            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(Color(0xF20E0F1E))
            .border(1.dp, JB.Line, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // prijedlozi YouTube Musica dok se tipka (s kvačicama, ispravnim imenima …)
        if (suggestions.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (s in suggestions) Suggestion(s) { onSuggestion(s) }
            }
        }
        ROWS.forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (r == 3) {
                    Key(icon = Icons.Rounded.KeyboardArrowUp, active = shift, weight = 1.5f) { shift = !shift }
                }
                for (ch in row) {
                    val label = if (shift) ch.uppercase() else ch.toString()
                    Key(label) { type(ch.toString()) }
                }
                if (r == 3) {
                    RepeatKey(Icons.AutoMirrored.Rounded.Backspace, weight = 1.5f) {
                        if (current.isNotEmpty()) change(current.dropLast(1))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Key(icon = Icons.Rounded.KeyboardHide, weight = 1.6f, onClick = onHide)
            Key("Obriši sve", weight = 2f, small = true) { change("") }
            Key("razmak", weight = 6f, small = true) { if (current.isNotEmpty() && !current.endsWith(" ")) change("$current ") }
            Key(doneLabel, icon = Icons.Rounded.Search.takeIf { doneLabel == "Traži" }, weight = 2.6f, primary = true, small = true, onClick = onDone)
        }
    }
}

@Composable
private fun RowScope.Key(
    label: String? = null,
    icon: ImageVector? = null,
    weight: Float = 1f,
    active: Boolean = false,
    primary: Boolean = false,
    small: Boolean = false,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .weight(weight)
            .height(66.dp)
            .clip(shape)
            .then(
                when {
                    primary || active -> Modifier.background(JB.ActivePill)
                    pressed -> Modifier.background(Color(0xFF3A3570))
                    else -> Modifier.background(JB.Button).border(1.dp, JB.ButtonBorder, shape)
                },
            )
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(28.dp))
                if (label != null) Box(Modifier.width(10.dp))
            }
            if (label != null) {
                Text(label, style = ts(if (small) 19.sp else 25.sp, FontWeight.Medium), maxLines = 1)
            }
        }
    }
}

@Composable
private fun Suggestion(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Row(
        Modifier
            .height(54.dp)
            .clip(shape)
            .background(JB.Button)
            .border(1.dp, JB.Accent.copy(alpha = 0.55f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = JB.Accent, modifier = Modifier.size(22.dp))
        Box(Modifier.width(10.dp))
        Text(text, style = ts(21.sp, FontWeight.Medium), maxLines = 1)
    }
}

/** Tipka koja se ponavlja dok se drži (brisanje). */
@Composable
private fun RowScope.RepeatKey(icon: ImageVector, weight: Float, action: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val act by rememberUpdatedState(action)
    LaunchedEffect(pressed) {
        if (pressed) {
            act()
            delay(450)
            while (true) {
                act()
                delay(70)
            }
        }
    }
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .weight(weight)
            .height(66.dp)
            .clip(shape)
            .background(if (pressed) Color(0xFF3A3570) else JB.Button)
            .border(1.dp, JB.ButtonBorder, shape)
            .clickable(interactionSource = src, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(28.dp))
    }
}
