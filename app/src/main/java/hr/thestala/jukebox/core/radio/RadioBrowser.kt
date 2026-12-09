package hr.thestala.jukebox.core.radio

import hr.thestala.jukebox.core.model.Country
import hr.thestala.jukebox.core.model.Station
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Klijent za radio-browser.info (javna baza internet radio stanica) — isti izvor
 * koji je koristio radio.html. Na Androidu nema "mixed content" ograničenja,
 * pa radio-proxy.php više ne treba: stream se pušta izravno.
 */
class RadioBrowser(private val http: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }

    private val servers = listOf(
        "https://de1.api.radio-browser.info",
        "https://de2.api.radio-browser.info",
        "https://nl1.api.radio-browser.info",
        "https://at1.api.radio-browser.info",
        "https://all.api.radio-browser.info",
    )
    @Volatile private var preferred = 0

    private suspend fun get(path: String, params: Map<String, String> = emptyMap()): JsonElement =
        withContext(Dispatchers.IO) {
            var last: Exception? = null
            for (i in servers.indices) {
                val idx = (preferred + i) % servers.size
                try {
                    val url = (servers[idx] + path).toHttpUrl().newBuilder().apply {
                        params.forEach { (k, v) -> addQueryParameter(k, v) }
                    }.build()
                    val req = Request.Builder().url(url).header("User-Agent", "TheStalaJukebox/1.0").build()
                    http.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                        val el = json.parseToJsonElement(resp.body?.string().orEmpty())
                        preferred = idx
                        return@withContext el
                    }
                } catch (e: Exception) {
                    last = e
                }
            }
            throw last ?: IOException("radio-browser nedostupan")
        }

    private fun s(o: JsonObject, k: String): String? =
        (o[k] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }

    private fun parseStations(el: JsonElement): List<Station> =
        (el as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val uuid = s(o, "stationuuid") ?: return@mapNotNull null
            val url = s(o, "url_resolved") ?: s(o, "url") ?: return@mapNotNull null
            if (s(o, "lastcheckok") == "0") return@mapNotNull null
            Station(
                uuid = uuid,
                name = (s(o, "name") ?: "Radio").trim(),
                url = url,
                favicon = s(o, "favicon")?.takeIf { it.startsWith("http") },
                country = s(o, "country"),
                countryCode = s(o, "countrycode"),
                tags = s(o, "tags"),
                bitrate = s(o, "bitrate")?.toIntOrNull()?.takeIf { it > 0 },
                codec = s(o, "codec"),
                language = s(o, "language"),
                homepage = s(o, "homepage"),
                votes = s(o, "votes")?.toIntOrNull(),
            )
        }.distinctBy { it.uuid }

    private val common = mapOf("hidebroken" to "true", "order" to "votes", "reverse" to "true")

    suspend fun search(name: String, limit: Int = 60): List<Station> =
        parseStations(get("/json/stations/search", common + mapOf("name" to name, "limit" to "$limit")))

    suspend fun byTag(tag: String, limit: Int = 80): List<Station> =
        parseStations(get("/json/stations/search", common + mapOf("tag" to tag, "tagExact" to "false", "limit" to "$limit")))

    suspend fun byCountry(code: String, limit: Int = 150): List<Station> =
        parseStations(get("/json/stations/search", common + mapOf("countrycode" to code, "limit" to "$limit")))

    suspend fun topVote(limit: Int = 60): List<Station> =
        parseStations(get("/json/stations/topvote/$limit", mapOf("hidebroken" to "true")))

    suspend fun topClick(limit: Int = 60): List<Station> =
        parseStations(get("/json/stations/topclick/$limit", mapOf("hidebroken" to "true")))

    suspend fun countries(): List<Country> =
        (get("/json/countries", mapOf("order" to "name", "hidebroken" to "true")) as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val code = s(o, "iso_3166_1") ?: return@mapNotNull null
            val count = s(o, "stationcount")?.toIntOrNull() ?: 0
            if (count < 1 || code.length != 2) null else Country(s(o, "name") ?: code, code.uppercase(), count)
        }.sortedBy { it.name }

    /** Javlja radio-browseru da je stanica puštena (koristi im za "popularno"). Greške se ignoriraju. */
    suspend fun click(uuid: String) {
        runCatching { get("/json/url/$uuid") }
    }
}
