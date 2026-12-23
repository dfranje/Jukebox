package hr.thestala.jukebox.core.yt

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Minimalni klijent za interni JSON API YouTube Musica ("InnerTube", klijent WEB_REMIX).
 * Isti API koji zove music.youtube.com u pregledniku i koji je stara PHP verzija
 * jukeboxa koristila preko biblioteke ytmusicapi.
 *
 * Koristi se SAMO za podatke (pretraga, izvođači, albumi, ljestvice, "sljedeće pjesme").
 * Reprodukcija ide preko službenog YouTube playera (vidi player/YtWebPlayer).
 */
class InnerTube(
    private val http: OkHttpClient,
    @Volatile var gl: String = "HR",
    @Volatile var hl: String = "en",
) {
    private val json = Json { ignoreUnknownKeys = true }
    @Volatile private var visitorData: String? = null

    private val hosts = listOf(
        "https://music.youtube.com/youtubei/v1/",
        "https://youtubei.googleapis.com/youtubei/v1/",
    )
    @Volatile private var hostIndex = 0

    private val clientVersion: String by lazy {
        val f = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        "1." + f.format(Date(System.currentTimeMillis() - 3L * 24 * 3600 * 1000)) + ".01.00"
    }

    private fun context(): JsonObject = buildJsonObject {
        put("client", buildJsonObject {
            put("clientName", "WEB_REMIX")
            put("clientVersion", clientVersion)
            put("hl", hl)
            put("gl", gl)
            visitorData?.let { put("visitorData", it) }
        })
        put("user", buildJsonObject { put("lockedSafetyMode", false) })
    }

    suspend fun post(endpoint: String, body: Map<String, JsonElement>): JsonElement = withContext(Dispatchers.IO) {
        val payload = JsonObject(mapOf("context" to context()) + body).toString()
        var lastError: Exception? = null
        for (attempt in hosts.indices) {
            val host = hosts[(hostIndex + attempt) % hosts.size]
            try {
                val req = Request.Builder()
                    .url(host + endpoint + "?prettyPrint=false")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .header("Origin", "https://music.youtube.com")
                    .header("Referer", "https://music.youtube.com/")
                    .header("X-YouTube-Client-Name", "67")
                    .header("X-YouTube-Client-Version", clientVersion)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
                    )
                    .apply { visitorData?.let { header("X-Goog-Visitor-Id", it) } }
                    .build()
                http.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IOException("InnerTube $endpoint HTTP ${resp.code}")
                    val el = json.parseToJsonElement(text)
                    if (visitorData == null) visitorData = YtParser.visitorData(el)
                    hostIndex = (hostIndex + attempt) % hosts.size
                    return@withContext el
                }
            } catch (e: Exception) {
                lastError = e
                // HTTP greška (npr. 404 za nepostojeći browseId) ne ovisi o hostu — ne pokušavaj drugi
                if (e is IOException && e.message?.startsWith("InnerTube") == true) throw e
            }
        }
        throw lastError ?: IOException("InnerTube $endpoint nedostupan")
    }

    /** Prijedlozi dok se tipka (kao u tražilici YouTube Musica). */
    suspend fun searchSuggestions(input: String): JsonElement =
        post("music/get_search_suggestions", mapOf("input" to JsonPrimitive(input)))

    suspend fun search(query: String, params: String? = null): JsonElement = post(
        "search",
        buildMap {
            put("query", JsonPrimitive(query))
            params?.let { put("params", JsonPrimitive(it)) }
        },
    )

    suspend fun browse(browseId: String, params: String? = null, formCountry: String? = null): JsonElement = post(
        "browse",
        buildMap {
            put("browseId", JsonPrimitive(browseId))
            params?.let { put("params", JsonPrimitive(it)) }
            formCountry?.let {
                put("formData", JsonObject(mapOf("selectedValues" to JsonArray(listOf(JsonPrimitive(it))))))
            }
        },
    )

    /**
     * "next" (red reprodukcije). S [continuation] vraća sljedeću stranicu istog
     * radija ("continuationContents.playlistPanelContinuation").
     */
    suspend fun next(
        videoId: String?,
        playlistId: String? = null,
        params: String? = null,
        songConfig: Boolean = false,
        continuation: String? = null,
    ): JsonElement = post(
        "next",
        buildMap {
            videoId?.let { put("videoId", JsonPrimitive(it)) }
            put("isAudioOnly", JsonPrimitive(true))
            put("enablePersistentPlaylistPanel", JsonPrimitive(true))
            put("tunerSettingValue", JsonPrimitive("AUTOMIX_SETTING_NORMAL"))
            playlistId?.let { put("playlistId", JsonPrimitive(it)) }
            params?.let { put("params", JsonPrimitive(it)) }
            continuation?.let { put("continuation", JsonPrimitive(it)) }
            if (songConfig) {
                put(
                    "watchEndpointMusicSupportedConfigs",
                    JsonObject(
                        mapOf(
                            "watchEndpointMusicConfig" to JsonObject(
                                mapOf(
                                    "hasPersistentPlaylistPanel" to JsonPrimitive(true),
                                    "musicVideoType" to JsonPrimitive("MUSIC_VIDEO_TYPE_ATV"),
                                ),
                            ),
                        ),
                    ),
                )
            }
        },
    )

    // ------------------------------------------------------------ youtube.com (klijent WEB)

    private val webVersion: String by lazy {
        val f = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        "2." + f.format(Date(System.currentTimeMillis() - 3L * 24 * 3600 * 1000)) + ".00.00"
    }
    private val webHosts = listOf(
        "https://www.youtube.com/youtubei/v1/",
        "https://youtubei.googleapis.com/youtubei/v1/",
    )
    @Volatile private var webHostIndex = 0

    /**
     * "next" kako ga zove youtube.com (klijent WEB). Samo tu je graf "Most replayed"
     * (frameworkUpdates → macroMarkersListEntity); YouTube Music ga ne šalje.
     */
    suspend fun nextWeb(videoId: String): JsonElement = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("context", buildJsonObject {
                put("client", buildJsonObject {
                    put("clientName", "WEB")
                    put("clientVersion", webVersion)
                    put("hl", hl)
                    put("gl", gl)
                })
            })
            put("videoId", videoId)
        }.toString()
        val errors = mutableListOf<String>()
        for (attempt in webHosts.indices) {
            val host = webHosts[(webHostIndex + attempt) % webHosts.size]
            try {
                val req = Request.Builder()
                    .url(host + "next?prettyPrint=false")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .header("Origin", "https://www.youtube.com")
                    .header("Referer", "https://www.youtube.com/")
                    .header("X-YouTube-Client-Name", "1")
                    .header("X-YouTube-Client-Version", webVersion)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
                    )
                    .build()
                http.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} ${text.take(120).replace(Regex("\\s+"), " ")}")
                    webHostIndex = (webHostIndex + attempt) % webHosts.size
                    return@withContext json.parseToJsonElement(text)
                }
            } catch (e: Exception) {
                errors += "${host.substringAfter("//").substringBefore('/')}: ${e.javaClass.simpleName} ${e.message}"
            }
        }
        throw IOException("YouTube next nije uspio (" + errors.joinToString("; ") + ")")
    }

    companion object {
        // filtri pretrage (iz ytmusicapi)
        const val P_SONGS = "EgWKAQIIAWoMEA4QChADEAQQCRAF"
        const val P_VIDEOS = "EgWKAQIQAWoMEA4QChADEAQQCRAF"
        // "next" kao radio (kao ytmusicapi get_watch_playlist(radio=True))
        const val P_RADIO = "wAEB"
        const val P_ALBUMS = "EgWKAQIYAWoMEA4QChADEAQQCRAF"
        const val P_ARTISTS = "EgWKAQIgAWoMEA4QChADEAQQCRAF"
        const val P_FEATURED_PLAYLISTS = "EgeKAQQoADgBagwQDhAKEAMQBBAJEAU="
        const val P_COMMUNITY_PLAYLISTS = "EgeKAQQoAEABagwQDhAKEAMQBBAJEAU="
    }
}
