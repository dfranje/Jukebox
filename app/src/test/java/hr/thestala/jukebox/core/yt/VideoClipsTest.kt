package hr.thestala.jukebox.core.yt

import hr.thestala.jukebox.core.model.TrackKind
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Isječci spota za pozadinu na tabletu (VideoClips). */
class VideoClipsTest {

    private fun heat(duration: Double, peaks: Map<Double, Double>): List<VideoClips.Heat> {
        val n = 100
        val d = duration / n
        return (0 until n).map { i ->
            val t = i * d + d / 2
            val score = peaks.entries.maxOf { (at, s) -> s * maxOf(0.0, 1 - kotlin.math.abs(t - at) / 6) }
            VideoClips.Heat(i * d, d, score.coerceAtLeast(0.1))
        }
    }

    private fun assertWellFormed(segs: List<Pair<Double, Double>>, duration: Double) {
        for ((a, b) in segs) {
            assertEquals(VideoClips.CLIP_SEC, b - a, 0.11)
            assertTrue("isječak $a nije na samom početku", a >= 6.0)
            assertTrue("isječak $b nije na samom kraju", b <= duration - 8.0)
        }
        for (i in 1 until segs.size) assertTrue("redom i bez preklapanja", segs[i].first >= segs[i - 1].second)
        assertTrue(segs.size <= VideoClips.MAX_CLIPS)
    }

    @Test
    fun pickTakesPeaksButNotIntroOrNonMusic() {
        val duration = 200.0
        // početak je uvijek "najgledaniji" (svi ga pogledaju), pravi vrhunci su na 60 i 150 s
        val h = heat(duration, mapOf(1.0 to 1.0, 60.0 to 0.9, 150.0 to 0.8, 100.0 to 0.7))
        val skip = listOf(95.0 to 108.0) // npr. glumljeni razgovor usred spota
        val segs = VideoClips.pick(h, duration, skip)
        assertWellFormed(segs, duration)
        assertTrue("vrhunac na 60 s", segs.any { (a, b) -> 60.0 in a..b })
        assertTrue("vrhunac na 150 s", segs.any { (a, b) -> 150.0 in a..b })
        assertTrue("dio bez glazbe se preskače", segs.none { (a, b) -> a < 109.0 && b > 94.0 })
        assertTrue("dovoljno isječaka", segs.size >= 5)
    }

    @Test
    fun pickWithoutHeatmapSpreadsOverTheVideo() {
        val segs = VideoClips.pick(emptyList(), 240.0, emptyList())
        assertWellFormed(segs, 240.0)
        assertEquals(VideoClips.MAX_CLIPS, segs.size)
        assertTrue(segs.first().first < 40 && segs.last().second > 200)
        assertTrue(VideoClips.pick(emptyList(), 15.0, emptyList()).isEmpty())
    }

    @Test
    fun musicVideoTitlesFromLabelChannelsMatch() {
        val song = hr.thestala.jukebox.core.model.Track(
            "s1", "Ezoterija", listOf(hr.thestala.jukebox.core.model.ArtistRef("Hladno Pivo", null)), kind = TrackKind.SONG,
        )
        fun video(title: String, artist: String) = hr.thestala.jukebox.core.model.Track(
            "v", title, listOf(hr.thestala.jukebox.core.model.ArtistRef(artist, null)), kind = TrackKind.VIDEO,
        )
        assertTrue(YtMusic.matches(song, video("HLADNO PIVO Ezoterija", "Hladno Pivo")))
        assertTrue(YtMusic.matches(song, video("HLADNO PIVO - Ezoterija (official video)", "MENART")))
        assertFalse(YtMusic.matches(song, video("Hladno Pivo - Princeza", "ramonathemuffin")))
        assertFalse(YtMusic.matches(song, video("Ezoterija", "Netko Drugi")))
    }

    @Test
    fun parsesHeatmapAndSponsorBlock() {
        val next = Json.parseToJsonElement(
            """{"frameworkUpdates":{"entityBatchUpdate":{"mutations":[
              {"payload":{"macroMarkersListEntity":{"markersList":{"markerType":"MARKER_TYPE_CHAPTERS","markers":[]}}}},
              {"payload":{"macroMarkersListEntity":{"markersList":{"markerType":"MARKER_TYPE_HEATMAP","markers":[
                {"startMillis":"2000","durationMillis":"2000","intensityScoreNormalized":0.5},
                {"startMillis":"0","durationMillis":"2000","intensityScoreNormalized":1}]}}}}]}}}""",
        )
        val h = VideoClips.parseHeatmap(next)
        assertEquals(2, h.size)
        assertEquals(0.0, h[0].startSec, 0.0)
        assertEquals(1.0, h[0].score, 0.0)
        assertEquals(2.0, h[1].durSec, 0.0)

        val sb = Json.parseToJsonElement(
            """[{"videoID":"other","segments":[{"segment":[1,2],"category":"music_offtopic"}]},
                {"videoID":"abc","segments":[{"segment":[0,12.5],"category":"music_offtopic"},{"segment":[5,6],"category":"sponsor"}]}]""",
        )
        assertEquals(listOf(0.0 to 12.5), VideoClips.parseSponsorBlock(sb, "abc"))
    }

    /**
     * Pravi podaci s YouTubea: "Pjesma" -> spot -> graf "Most replayed" -> isječci.
     * Treba internet: JUKEBOX_NET_TESTS=1 (u CI-ju).
     */
    @Test
    fun realSongGetsClipsFromItsMusicVideo() = runBlocking {
        assumeTrue(System.getenv("JUKEBOX_NET_TESTS") == "1")
        val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
        val yt = YtMusic(InnerTube(http))
        for (q in listOf("Jelena Rozga Bižuterija", "Severina Italiana", "Hladno pivo Ezoterija")) {
            val song = yt.searchSongs(q).firstOrNull { it.kind == TrackKind.SONG }
            assertNotNull("pjesma za \"$q\"", song)
            for (v in yt.searchVideos("${song!!.title} ${song.artistText}").take(5)) {
                println("isječci:   kandidat ${v.videoId} \"${v.title}\" (${v.artistText}, ${v.durationSec} s, ${v.kind}) podudara se: ${YtMusic.matches(song, v)}")
            }
            val video = yt.musicVideo(song)
            println("isječci: \"${song.title}\" (${song.videoId}, ${song.durationSec} s) -> spot ${video?.videoId} \"${video?.title}\"")
            assertNotNull("spot za ${song.title}", video)
            assertFalse(video!!.isSong)
            val heat = try {
                VideoClips.parseHeatmap(yt.api.nextWeb(video.videoId))
            } catch (e: Exception) {
                println("isječci: graf nije dohvaćen: ${e.message}")
                emptyList()
            }
            println("isječci: graf ${heat.size} dijelova, vrhunac na ${heat.maxByOrNull { it.score }?.startSec} s")
            val clips = VideoClips(yt, http).forTrack(song)
            println("isječci: ${clips?.segments}")
            assertNotNull(clips)
            assertTrue("isječci za ${song.title}", clips!!.segments.size >= 3)
        }
    }
}
