package hr.thestala.jukebox.shared

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Zajednički kod Jukeboxa (box) i Jukebox Ekrana (tablet).
 *
 * Box na lokalnoj mreži:
 *  - objavljuje se preko NSD/mDNS ([NSD_TYPE]) i UDP beaconom na [BEACON_PORT]
 *  - na TCP portu [TCP_PORT] šalje JSON poruke, jednu po retku ([RemoteState], [RemoteLyrics])
 * Tablet samo prikazuje — ne šalje naredbe, pa netko na Wi-Fiju ne može ništa promijeniti.
 */
object Remote {
    const val VERSION = 1
    const val TCP_PORT = 47321
    const val BEACON_PORT = 47322
    const val NSD_TYPE = "_jukebox._tcp"
    const val BEACON_PREFIX = "JUKEBOX1"

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        isLenient = true
    }

    /** Beacon: "JUKEBOX1|<port>|<ime>" */
    fun beacon(port: Int, name: String) = "$BEACON_PREFIX|$port|${name.replace('|', ' ')}"

    fun parseBeacon(s: String): Pair<Int, String>? {
        val p = s.trim().split('|')
        if (p.size < 3 || p[0] != BEACON_PREFIX) return null
        val port = p[1].toIntOrNull() ?: return null
        return port to p[2]
    }
}

@Serializable
data class RemoteTrack(val title: String, val artist: String = "", val thumbnail: String? = null)

@Serializable
data class RemoteState(
    val t: String = "state",
    val v: Int = Remote.VERSION,
    val box: String = "Jukebox",
    /** none | youtube | radio */
    val source: String = "none",
    val playing: Boolean = false,
    val loading: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val thumbnail: String? = null,
    /** YouTube video koji box upravo svira (za utišani video na tabletu). */
    val videoId: String? = null,
    /** Sekunde; vrijede u trenutku slanja (tablet sam dodaje proteklo vrijeme). */
    val position: Double = 0.0,
    val duration: Double = 0.0,
    val station: String? = null,
    val stationLogo: String? = null,
    val radioTitle: String? = null,
    val next: List<RemoteTrack> = emptyList(),
    /** Na boxu je otvoren ekran s tekstom pjesme (tablet ga tada i sam prikaže). */
    val lyricsOpen: Boolean = false,
    /** Ključ teksta pjesme koja svira ([RemoteLyrics.key]); null = tekst nije pronađen. */
    val lyricsKey: String? = null,
    /** Pomak teksta u ms (+ = tekst kasni). */
    val offsetMs: Int = 0,
    /** Isječci spota pjesme koja svira (pozadina na tabletu); null = još nisu pronađeni ili spota nema. */
    val clips: RemoteClips? = null,
)

/**
 * Najzanimljiviji dijelovi spota (YouTube "Most replayed", bez dijelova bez glazbe).
 * Tablet ih redom pušta utišane kao pozadinu.
 */
@Serializable
data class RemoteClips(
    /** [RemoteState.videoId] pjesme za koju vrijede */
    val key: String,
    /** spot iz kojeg su isječci (box često svira "Pjesmu", a ne sam spot) */
    val videoId: String,
    /** redom kako idu u spotu; prazno = tablet ih sam rasporedi po spotu */
    val segments: List<ClipSegment> = emptyList(),
)

/** Sekunde od početka spota. */
@Serializable
data class ClipSegment(val start: Double, val end: Double)

@Serializable
data class LyricLine(val ms: Long, val text: String)

@Serializable
data class RemoteLyrics(
    val t: String = "lyrics",
    val key: String,
    val synced: List<LyricLine> = emptyList(),
    val plain: String? = null,
    val source: String? = null,
)
