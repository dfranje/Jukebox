package hr.thestala.jukebox.core.yt

import android.util.Log
import hr.thestala.jukebox.core.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Najzanimljiviji dijelovi spota pjesme koja svira (pozadina na tabletu).
 *
 *  1. spot: box obično svira "Pjesmu" (zvuk + naslovnica); [YtMusic.musicVideo] pronađe njezin spot
 *  2. "Most replayed" s YouTubea: graf iznad trake napretka (ima ga video s barem ~50 000 pregleda)
 *  3. SponsorBlock: dijelovi spota bez glazbe (uvod, odjavna špica, glumljeni razgovor) se preskaču
 *
 * Iz toga [pick] složi do [MAX_CLIPS] isječaka od [CLIP_SEC] sekundi, redom kako idu u spotu.
 * Tablet ih pušta utišane preko službenog YouTube playera (ništa se ne preuzima).
 */
class VideoClips(private val yt: YtMusic, http: OkHttpClient) {

    /** [segments]: (početak, kraj) u sekundama, redom kako idu u spotu. */
    data class Clips(val videoId: String, val segments: List<Pair<Double, Double>>)

    /** Jedan dio grafa "Most replayed" (sekunde; [score] 0..1). */
    data class Heat(val startSec: Double, val durSec: Double, val score: Double)

    private val sbHttp = http.newBuilder().callTimeout(8, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = object : LinkedHashMap<String, Clips>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Clips>?) = size > 60
    }

    /** Isječci spota pjesme [track]; null ako spot nije pronađen. */
    suspend fun forTrack(track: Track): Clips? {
        synchronized(cache) { cache[track.videoId] }?.let { return it }
        val video = try {
            yt.musicVideo(track)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return null
        val heat = try {
            parseHeatmap(yt.api.nextWeb(video.videoId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.i(TAG, "most replayed za ${video.videoId}: $e")
            emptyList()
        }
        val duration = heat.lastOrNull()?.let { it.startSec + it.durSec } ?: video.durationSec?.toDouble() ?: 0.0
        val offTopic = try {
            sponsorBlock(video.videoId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        val clips = Clips(video.videoId, pick(heat, duration, offTopic))
        Log.i(TAG, "isječci za \"${track.title}\": spot ${video.videoId}, ${clips.segments.size} isječaka (graf: ${heat.isNotEmpty()}, bez glazbe: ${offTopic.size})")
        synchronized(cache) { cache[track.videoId] = clips }
        return clips
    }

    /**
     * SponsorBlock: dijelovi spota bez glazbe ("music_offtopic").
     * Šalje se samo početak SHA-256 sažetka ID-a videa (kako SponsorBlock preporučuje).
     */
    private suspend fun sponsorBlock(videoId: String): List<Pair<Double, Double>> = withContext(Dispatchers.IO) {
        val hash = MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val req = Request.Builder()
            .url("https://sponsor.ajay.app/api/skipSegments/${hash.take(4)}?category=music_offtopic")
            .header("User-Agent", "Jukebox/1.0 (Android)")
            .build()
        sbHttp.newCall(req).execute().use { resp ->
            if (resp.code == 404) return@withContext emptyList()
            if (!resp.isSuccessful) return@withContext emptyList()
            parseSponsorBlock(json.parseToJsonElement(resp.body?.string().orEmpty()), videoId)
        }
    }

    companion object {
        private const val TAG = "JukeboxClips"
        /** trajanje jednog isječka (s) */
        const val CLIP_SEC = 8.0
        const val MAX_CLIPS = 8
        private const val MIN_CLIPS = 5
        /** ispod ovoga dio spota nije "najgledaniji" */
        private const val MIN_SCORE = 0.3
        /** razmak između isječaka (s) */
        private const val GAP_SEC = 4.0

        /** Graf "Most replayed" iz odgovora "next" (klijent WEB). */
        fun parseHeatmap(root: JsonElement?): List<Heat> {
            val lists = root.findAll("macroMarkersListEntity").mapNotNull { it["markersList"] }
            val heat = lists.firstOrNull { it["markerType"].str() == "MARKER_TYPE_HEATMAP" } ?: return emptyList()
            return heat["markers"].list().mapNotNull { m ->
                val start = m["startMillis"].str()?.toDoubleOrNull() ?: return@mapNotNull null
                val dur = m["durationMillis"].str()?.toDoubleOrNull() ?: return@mapNotNull null
                val score = m["intensityScoreNormalized"].str()?.toDoubleOrNull() ?: 0.0
                Heat(start / 1000.0, dur / 1000.0, score)
            }.sortedBy { it.startSec }
        }

        /** Odgovor SponsorBlocka (s početkom sažetka): segmenti samo za [videoId]. */
        fun parseSponsorBlock(root: JsonElement?, videoId: String): List<Pair<Double, Double>> =
            root.list().filter { it["videoID"].str() == videoId }
                .flatMap { it["segments"].list() }
                .filter { it["category"].str() == "music_offtopic" }
                .mapNotNull { s ->
                    val seg = s["segment"].list()
                    val a = seg.getOrNull(0).str()?.toDoubleOrNull() ?: return@mapNotNull null
                    val b = seg.getOrNull(1).str()?.toDoubleOrNull() ?: return@mapNotNull null
                    if (b > a) a to b else null
                }

        /**
         * Isječci spota trajanja [duration] s: prvo najgledanija mjesta iz grafa [heat],
         * pa (ako ih je premalo) ravnomjerno po spotu. Bez početka i kraja spota i bez
         * dijelova bez glazbe ([skip]). Redom kako idu u spotu.
         */
        fun pick(heat: List<Heat>, duration: Double, skip: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
            if (duration < CLIP_SEC * 3) return emptyList()
            // početak (svi ga gledaju pa je na grafu uvijek "najgledaniji") i kraj spota se ne uzimaju
            val lo = maxOf(6.0, duration * 0.06)
            val hi = duration - maxOf(8.0, duration * 0.05)
            if (hi - lo < CLIP_SEC * 2) return emptyList()
            val chosen = mutableListOf<Pair<Double, Double>>()
            fun allowed(a: Double, b: Double) = a >= lo && b <= hi && skip.none { (s, e) -> a < e + 1 && b > s - 1 }
            fun free(a: Double, b: Double) = chosen.none { (s, e) -> a < e + GAP_SEC && b > s - GAP_SEC }
            fun tryAdd(a: Double): Boolean {
                val b = a + CLIP_SEC
                if (chosen.size >= MAX_CLIPS || !allowed(a, b) || !free(a, b)) return false
                chosen += a to b
                return true
            }
            for (h in heat.sortedByDescending { it.score }) {
                if (chosen.size >= MAX_CLIPS || h.score < MIN_SCORE) break
                // isječak počinje malo prije vrhunca
                val peak = h.startSec + h.durSec / 2
                if (!tryAdd((peak - CLIP_SEC * 0.35).coerceAtLeast(lo))) tryAdd(peak)
            }
            if (chosen.size < MIN_CLIPS) {
                val n = MAX_CLIPS
                for (i in 0 until n) tryAdd(lo + (hi - lo - CLIP_SEC) * (i + 0.5) / n)
            }
            return chosen.sortedBy { it.first }.map { (a, b) -> round1(a) to round1(b) }
        }

        private fun round1(v: Double) = (v * 10).roundToInt() / 10.0
    }
}
