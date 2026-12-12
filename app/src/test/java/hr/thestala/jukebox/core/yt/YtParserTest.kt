package hr.thestala.jukebox.core.yt

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Oblik odgovora preuzet iz provjere na GitHub Actions (.github/scripts/radio-probe.js):
 * prva stranica radija ima "playlistPanelRenderer", nastavak ima
 * "continuationContents.playlistPanelContinuation"; token je u
 * "continuations[0].nextRadioContinuationData.continuation".
 */
class YtParserTest {
    private fun video(id: String, title: String, artist: String, album: String) = """
        {"playlistPanelVideoRenderer": {
          "videoId": "$id",
          "title": {"runs": [{"text": "$title"}]},
          "longBylineText": {"runs": [
            {"text": "$artist", "navigationEndpoint": {"browseEndpoint": {"browseId": "UC$artist",
              "browseEndpointContextSupportedConfigs": {"browseEndpointContextMusicConfig": {"pageType": "MUSIC_PAGE_TYPE_ARTIST"}}}}},
            {"text": " • "},
            {"text": "$album", "navigationEndpoint": {"browseEndpoint": {"browseId": "MPRE$album",
              "browseEndpointContextSupportedConfigs": {"browseEndpointContextMusicConfig": {"pageType": "MUSIC_PAGE_TYPE_ALBUM"}}}}},
            {"text": " • "}, {"text": "1994"}]},
          "lengthText": {"runs": [{"text": "4:17"}]},
          "navigationEndpoint": {"watchEndpoint": {"videoId": "$id",
            "watchEndpointMusicSupportedConfigs": {"watchEndpointMusicConfig": {"musicVideoType": "MUSIC_VIDEO_TYPE_ATV"}}}}
        }}
    """.trimIndent()

    private val firstPage = """
        {"contents": {"singleColumnMusicWatchNextResultsRenderer": {"tabbedRenderer": {"watchNextTabbedResultsRenderer": {"tabs": [
          {"tabRenderer": {"content": {"musicQueueRenderer": {"content": {"playlistPanelRenderer": {
            "contents": [${video("aaaaaaaaaaa", "Cesarica", "Oliver", "Sve")}, ${video("bbbbbbbbbbb", "Bez tebe", "Oliver", "Teško")}],
            "continuations": [{"nextRadioContinuationData": {"continuation": "TOKEN1"}}]
          }}}}}}]}}}}}
    """.trimIndent()

    private val nextPage = """
        {"continuationContents": {"playlistPanelContinuation": {
          "contents": [${video("bbbbbbbbbbb", "Bez tebe", "Oliver", "Teško")}, ${video("ccccccccccc", "Kiše jesenje", "Prljavo", "Lupi")}],
          "continuations": [{"nextRadioContinuationData": {"continuation": "TOKEN2"}}]
        }}}
    """.trimIndent()

    @Test
    fun firstRadioPage() {
        val (items, token) = YtParser.parseNextPage(Json.parseToJsonElement(firstPage))
        assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb"), items.map { it.primary.videoId })
        assertEquals("Cesarica", items[0].primary.title)
        assertEquals("MPRESve", items[0].primary.album?.browseId)
        assertEquals(true, items[0].primary.isSong)
        assertEquals(257, items[0].primary.durationSec)
        assertEquals("TOKEN1", token)
    }

    @Test
    fun continuationPage() {
        val (items, token) = YtParser.parseNextPage(Json.parseToJsonElement(nextPage))
        assertEquals(listOf("bbbbbbbbbbb", "ccccccccccc"), items.map { it.primary.videoId })
        assertEquals("TOKEN2", token)
    }

    @Test
    fun lastPageHasNoToken() {
        val json = """{"continuationContents": {"playlistPanelContinuation": {"contents": [${video("ddddddddddd", "X", "Y", "Z")}]}}}"""
        val (items, token) = YtParser.parseNextPage(Json.parseToJsonElement(json))
        assertEquals(1, items.size)
        assertNull(token)
    }

    @Test
    fun suggestions() {
        val json = """
            {"contents": [
              {"searchSuggestionsSectionRenderer": {"contents": [
                {"searchSuggestionRenderer": {"suggestion": {"runs": [{"text": "zdravko "}, {"text": "colic", "bold": true}]}}},
                {"searchSuggestionRenderer": {"suggestion": {"runs": [{"text": "zdravko čolić"}]}}},
                {"searchSuggestionRenderer": {"suggestion": {"runs": [{"text": "Zdravko Colic"}]}}}
              ]}},
              {"searchSuggestionsSectionRenderer": {"contents": [
                {"musicResponsiveListItemRenderer": {"flexColumns": []}},
                {"searchSuggestionRenderer": {"suggestion": {"runs": [{"text": "ne smije biti"}]}}}
              ]}}
            ]}
        """.trimIndent()
        assertEquals(listOf("zdravko colic", "zdravko čolić"), YtParser.parseSuggestions(Json.parseToJsonElement(json)))
    }
}
