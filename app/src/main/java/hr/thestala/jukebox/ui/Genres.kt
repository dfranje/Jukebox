package hr.thestala.jukebox.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nightlife
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import hr.thestala.jukebox.R

/**
 * Žanr na početnom ekranu / u "Žanrovi".
 * Prvih šest ima fotografiju s dizajna; ostali gradijent i ikonu u istom stilu.
 */
data class GenreDef(
    val key: String,
    val label: String,
    val image: Int? = null,
    val icon: ImageVector? = null,
    val colors: List<Color> = listOf(Color(0xFF6D28D9), Color(0xFF1E1B4B)),
    /** nazivi kategorije u YouTube Music "Moods & genres" */
    val aliases: List<String>,
    /** rezervna pretraga playlista */
    val query: String,
    /** skupine izvođača domaće scene prikazane na vrhu (data/ExYu) */
    val exYu: List<String> = emptyList(),
)

object Genres {
    val all = listOf(
        GenreDef("rock", "Rock", image = R.drawable.genre_rock, aliases = listOf("Rock"), query = "rock classics"),
        GenreDef("pop", "Pop", image = R.drawable.genre_pop, aliases = listOf("Pop"), query = "pop hits"),
        GenreDef("dance", "Dance", image = R.drawable.genre_dance, aliases = listOf("Dance & Electronic", "Dance"), query = "dance hits"),
        GenreDef("hiphop", "Hip-Hop", image = R.drawable.genre_hiphop, aliases = listOf("Hip-Hop", "Hip-hop", "Rap"), query = "hip hop hits"),
        GenreDef("electronic", "Electronic", image = R.drawable.genre_electronic, aliases = listOf("Electronic", "Dance & Electronic"), query = "electronic music"),
        GenreDef("jazz", "Jazz", image = R.drawable.genre_jazz, aliases = listOf("Jazz"), query = "jazz classics"),
        GenreDef("domace", "Domaće", icon = Icons.Rounded.Flag, colors = listOf(Color(0xFFE11D48), Color(0xFF1E3A8A)), aliases = emptyList(), query = "hrvatski hitovi", exYu = listOf("pop", "rock", "dalmacija", "nova")),
        // "Folk & Acoustic" na YouTube Musicu je američki folk — narodna se traži po imenu
        GenreDef("narodna", "Narodna", icon = Icons.Rounded.Celebration, colors = listOf(Color(0xFFF59E0B), Color(0xFF7C2D12)), aliases = emptyList(), query = "narodna muzika", exYu = listOf("narodna")),
        GenreDef("exyurock", "Ex-YU rock", icon = Icons.Rounded.MusicNote, colors = listOf(Color(0xFF7C3AED), Color(0xFF450A0A)), aliases = emptyList(), query = "ex yu rock", exYu = listOf("rock")),
        GenreDef("dalmatinska", "Dalmatinska", icon = Icons.Rounded.BeachAccess, colors = listOf(Color(0xFF0EA5E9), Color(0xFF1E3A8A)), aliases = emptyList(), query = "dalmatinske pjesme", exYu = listOf("dalmacija")),
        GenreDef("rnb", "R&B", icon = Icons.Rounded.Mic, colors = listOf(Color(0xFFDB2777), Color(0xFF4C1D95)), aliases = listOf("R&B & Soul", "R&B"), query = "r&b hits"),
        GenreDef("metal", "Metal", icon = Icons.Rounded.Whatshot, colors = listOf(Color(0xFF52525B), Color(0xFF7F1D1D)), aliases = listOf("Metal"), query = "metal classics"),
        GenreDef("80s", "80-e", icon = Icons.Rounded.Album, colors = listOf(Color(0xFFEC4899), Color(0xFF3730A3)), aliases = listOf("1980s", "80s"), query = "80s hits"),
        GenreDef("90s", "90-e", icon = Icons.Rounded.Radio, colors = listOf(Color(0xFF14B8A6), Color(0xFF312E81)), aliases = listOf("1990s", "90s"), query = "90s hits"),
        GenreDef("country", "Country", icon = Icons.Rounded.Landscape, colors = listOf(Color(0xFFD97706), Color(0xFF78350F)), aliases = listOf("Country & Americana", "Country"), query = "country hits"),
        GenreDef("latin", "Latino", icon = Icons.Rounded.WbSunny, colors = listOf(Color(0xFFF97316), Color(0xFFBE123C)), aliases = listOf("Latin"), query = "latin hits"),
        GenreDef("reggae", "Reggae", icon = Icons.Rounded.Spa, colors = listOf(Color(0xFF16A34A), Color(0xFFCA8A04)), aliases = listOf("Reggae & Caribbean", "Reggae"), query = "reggae classics"),
        GenreDef("classical", "Klasika", icon = Icons.Rounded.Piano, colors = listOf(Color(0xFF94A3B8), Color(0xFF1E293B)), aliases = listOf("Classical"), query = "classical music"),
        GenreDef("blues", "Blues", icon = Icons.Rounded.NightsStay, colors = listOf(Color(0xFF2563EB), Color(0xFF0F172A)), aliases = listOf("Blues"), query = "blues classics"),
        GenreDef("chill", "Chill", icon = Icons.Rounded.SelfImprovement, colors = listOf(Color(0xFF06B6D4), Color(0xFF1E1B4B)), aliases = listOf("Chill"), query = "chill hits"),
        GenreDef("party", "Party", icon = Icons.Rounded.Nightlife, colors = listOf(Color(0xFFA855F7), Color(0xFFDB2777)), aliases = listOf("Party"), query = "party hits"),
        GenreDef("workout", "Energija", icon = Icons.Rounded.Bolt, colors = listOf(Color(0xFFEAB308), Color(0xFFDC2626)), aliases = listOf("Workout", "Energy Boosters"), query = "workout hits"),
    )

    fun byKey(key: String) = all.firstOrNull { it.key == key }
}

/** Radio kategorije (radio-browser oznake). */
data class RadioCategory(val key: String, val label: String, val icon: ImageVector, val colors: List<Color>)
