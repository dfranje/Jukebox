package hr.thestala.jukebox.core.lyrics

import android.util.Log
import hr.thestala.jukebox.core.model.Track
import hr.thestala.jukebox.core.yt.YtMusic
import hr.thestala.jukebox.shared.LyricLine
import hr.thestala.jukebox.shared.Lrc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Tekstovi pjesama (traže se sami za svaku pjesmu koja svira).
 *  1) LRCLIB (besplatno, bez ključa) — tekst s vremenskim oznakama za većinu poznatijih pjesama
 *  2) YouTube Music — tekst bez oznaka (LyricFind / Musixmatch)
 */
class LyricsRepo(private val http: OkHttpClient, private val yt: YtMusic) {

    data class Lyrics(
        /** videoId pjesme za koju je tekst */
        val key: String,
        val synced: List<LyricLine>,
        val plain: String?,
        val source: String,
    ) {
        val hasSynced: Boolean get() = synced.isNotEmpty()
    }

    @Serializable
    private data class LrcLibItem(
        val id: Long = 0,
        val trackName: String? = null,
        val artistName: String? = null,
        val albumName: String? = null,
        val duration: Double? = null,
        val instrumental: Boolean = false,
        val plainLyrics: String? = null,
        val syncedLyrics: String? = null,
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private val cache = ConcurrentHashMap<String, Lyrics>()
    private val missing = ConcurrentHashMap<String, Long>()

    fun cached(videoId: String): Lyrics? = cache[videoId]

    /** Tekst za pjesmu (null = nije pronađen). Rezultat se pamti dok aplikacija radi. */
    suspend fun forTrack(song: Track): Lyrics? {
        val key = song.videoId
        cache[key]?.let { return it }
        missing[key]?.let { if (System.currentTimeMillis() - it < 20 * 60_000) return null }
        val r = withContext(Dispatchers.IO) { runCatching { find(song) }.onFailure { Log.w(TAG, "tekst: $it") }.getOrNull() }
        if (r != null) cache[key] = r else missing[key] = System.currentTimeMillis()
        // traži se za svaku pjesmu, pa predmemorija ne smije rasti bez kraja
        if (cache.size > 300) cache.keys.take(cache.size - 250).forEach { cache.remove(it) }
        if (missing.size > 500) missing.keys.take(missing.size - 400).forEach { missing.remove(it) }
        Log.i(TAG, "tekst \"${song.title}\": ${r?.let { "${it.source}, ${if (it.hasSynced) "${it.synced.size} redaka s oznakama" else "bez oznaka"}" } ?: "nema"}")
        return r
    }

    private suspend fun find(song: Track): Lyrics? {
        val (rawTitle, artistFromTitle) = YtMusic.splitArtistTitle(song.title)
        val title = YtMusic.cleanSongTitle(rawTitle)
        val artists = (song.artists.map { it.name } + listOfNotNull(artistFromTitle))
            .map { it.removeSuffix(" - Topic").trim() }.filter { it.isNotBlank() }
        val artist = artists.firstOrNull() ?: ""
        val dur = song.durationSec?.takeIf { it > 0 }

        // 1) točno podudaranje (LRCLIB sam uspoređuje i trajanje)
        if (artist.isNotEmpty()) {
            val exact = runCatching { lrcGet(artist, title, dur) }.getOrNull()
            if (exact != null && exact.syncedLyrics != null && accept(exact, title, artists, dur, strictDuration = true)) {
                return exact.toLyrics(song.videoId)
            }
        }
        // 2) pretraga (naslov + izvođač, pa slobodan upit; i bez kvačica)
        val queries = buildList {
            add(mapOf("track_name" to title, "artist_name" to artist))
            add(mapOf("q" to "$artist $title".trim()))
            val a2 = ascii(artist)
            val t2 = ascii(title)
            if (a2 != artist || t2 != title) add(mapOf("q" to "$a2 $t2".trim()))
        }
        val seen = HashSet<Long>()
        val cands = ArrayList<LrcLibItem>()
        for (q in queries) {
            val r = runCatching { lrcSearch(q) }.getOrDefault(emptyList())
            r.filter { seen.add(it.id) }.forEach { cands.add(it) }
            if (cands.any { it.syncedLyrics != null && accept(it, title, artists, dur, strictDuration = true) }) break
        }
        val good = cands.filter { !it.instrumental && accept(it, title, artists, dur, strictDuration = false) }
        val best = good
            .sortedWith(
                compareByDescending<LrcLibItem> { it.syncedLyrics != null && durOk(it, dur, 8) }
                    .thenBy { if (dur != null && it.duration != null) abs(it.duration - dur) else 99.0 },
            )
            .firstOrNull()
        if (best != null && (best.syncedLyrics != null || best.plainLyrics != null)) {
            // oznake vremena vrijede samo ako je snimka (skoro) iste duljine
            return if (best.syncedLyrics != null && durOk(best, dur, 8)) best.toLyrics(song.videoId)
            else Lyrics(song.videoId, emptyList(), best.plainLyrics ?: stripTimes(best.syncedLyrics), "LRCLIB")
        }
        // 3) YouTube Music
        val ytl = runCatching { yt.lyrics(song.videoId) }.getOrNull()
        if (ytl != null) return Lyrics(song.videoId, emptyList(), ytl.first, ytl.second ?: "YouTube Music")
        return null
    }

    private fun LrcLibItem.toLyrics(key: String): Lyrics {
        val lines = Lrc.parse(syncedLyrics)
        return if (lines.size >= 4) Lyrics(key, lines, plainLyrics, "LRCLIB")
        else Lyrics(key, emptyList(), plainLyrics ?: stripTimes(syncedLyrics), "LRCLIB")
    }

    private fun stripTimes(lrc: String?): String? =
        lrc?.lines()?.joinToString("\n") { it.replace(Regex("""\[[^]]*]"""), "").trim() }?.trim()

    private fun durOk(it: LrcLibItem, dur: Int?, tolerance: Int): Boolean =
        dur == null || it.duration == null || abs(it.duration - dur) <= tolerance

    private fun accept(it: LrcLibItem, title: String, artists: List<String>, dur: Int?, strictDuration: Boolean): Boolean {
        val t1 = YtMusic.normTitle(title)
        val t2 = YtMusic.normTitle(it.trackName ?: return false)
        if (t1.isEmpty() || t2.isEmpty()) return false
        val titleOk = t1 == t2 || (t1.length >= 4 && (t2.startsWith(t1) || t1.startsWith(t2)))
        if (!titleOk) return false
        val a = YtMusic.norm(it.artistName ?: "").replace(" ", "")
        if (artists.isNotEmpty() && a.isNotEmpty()) {
            val ok = artists.any { x ->
                val n = YtMusic.norm(x).replace(" ", "")
                n.isNotEmpty() && (a.contains(n) || n.contains(a))
            }
            if (!ok) return false
        }
        if (dur != null && it.duration != null && abs(it.duration - dur) > (if (strictDuration) 4 else 20)) return false
        return true
    }

    private fun ascii(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "").replace("đ", "d").replace("Đ", "D")

    private fun lrcGet(artist: String, title: String, dur: Int?): LrcLibItem? {
        val url = BASE.toHttpUrl().newBuilder().addPathSegments("api/get")
            .addQueryParameter("artist_name", artist)
            .addQueryParameter("track_name", title)
            .apply { if (dur != null) addQueryParameter("duration", dur.toString()) }
            .build()
        val body = fetch(url.toString()) ?: return null
        return json.decodeFromString(LrcLibItem.serializer(), body)
    }

    private fun lrcSearch(params: Map<String, String>): List<LrcLibItem> {
        val b = BASE.toHttpUrl().newBuilder().addPathSegments("api/search")
        params.forEach { (k, v) -> if (v.isNotBlank()) b.addQueryParameter(k, v) }
        val body = fetch(b.build().toString()) ?: return emptyList()
        return json.decodeFromString(ListSerializer(LrcLibItem.serializer()), body)
    }

    private fun fetch(url: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", "Jukebox/1.0 (Android)").build()
        http.newCall(req).execute().use { r ->
            if (r.code == 404) return null
            if (!r.isSuccessful) throw java.io.IOException("LRCLIB HTTP ${r.code}")
            return r.body?.string()
        }
    }

    companion object {
        private const val TAG = "JukeboxLyrics"
        private const val BASE = "https://lrclib.net/"
    }
}
