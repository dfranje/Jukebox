package hr.thestala.jukebox.core.yt

import hr.thestala.jukebox.core.model.AlbumItem
import hr.thestala.jukebox.core.model.AlbumRef
import hr.thestala.jukebox.core.model.ArtistItem
import hr.thestala.jukebox.core.model.ArtistRef
import hr.thestala.jukebox.core.model.BrowsePage
import hr.thestala.jukebox.core.model.GenreCategory
import hr.thestala.jukebox.core.model.MoreLink
import hr.thestala.jukebox.core.model.MusicItem
import hr.thestala.jukebox.core.model.PageHeader
import hr.thestala.jukebox.core.model.PlaylistItem
import hr.thestala.jukebox.core.model.Section
import hr.thestala.jukebox.core.model.Track
import hr.thestala.jukebox.core.model.TrackKind
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Generički parser InnerTube (YouTube Music) odgovora.
 *
 * Ne oslanja se na nazive sekcija ni na jezik, nego na strukturu: vrstu
 * renderera, browse pageType i musicVideoType. Zato radi jednako za
 * pretragu, stranicu izvođača, album, playlistu, ljestvice i "next".
 *
 * Ključna stvar za ovu aplikaciju je musicVideoType:
 *   MUSIC_VIDEO_TYPE_ATV  -> "Pjesma" (radio/studijska verzija, samo zvuk)
 *   MUSIC_VIDEO_TYPE_OMV  -> službeni spot
 *   MUSIC_VIDEO_TYPE_UGC  -> korisnički video
 */
object YtParser {

    /** Kontekst koji se nasljeđuje na stavke (npr. pjesme albuma nemaju svoju sliku ni izvođača). */
    data class Ctx(
        val artists: List<ArtistRef> = emptyList(),
        val album: AlbumRef? = null,
        val thumbnail: String? = null,
    )

    private const val PT_ARTIST = "MUSIC_PAGE_TYPE_ARTIST"
    private const val PT_USER_CHANNEL = "MUSIC_PAGE_TYPE_USER_CHANNEL"
    private const val PT_ALBUM = "MUSIC_PAGE_TYPE_ALBUM"
    private const val PT_PLAYLIST = "MUSIC_PAGE_TYPE_PLAYLIST"

    private val SHELF_KEYS = setOf(
        "musicCarouselShelfRenderer",
        "musicShelfRenderer",
        "musicPlaylistShelfRenderer",
        "gridRenderer",
        "musicCardShelfRenderer",
    )

    private val TYPE_WORDS = setOf(
        "song", "songs", "video", "videos", "album", "albums", "single", "singles", "ep",
        "artist", "artists", "playlist", "playlists", "episode", "podcast", "profile",
        "station", "chart", "community playlist", "featured playlist",
    )

    private val DURATION = Regex("""^\d{1,2}(:\d{2}){1,2}$""")
    private val YEAR = Regex("""^(19|20)\d{2}$""")
    private val VIEWS = Regex(
        """(views|plays|subscribers|monthly audience|listeners|likes|pregled|slušanja|pretplatnik)""",
        RegexOption.IGNORE_CASE,
    )

    // ------------------------------------------------------------ osnovno

    fun parseDuration(text: String?): Int? {
        val t = text?.trim() ?: return null
        if (!DURATION.matches(t)) return null
        return t.split(':').fold(0) { acc, p -> acc * 60 + (p.toIntOrNull() ?: 0) }
    }

    /** Najveća sličica + nadogradnja na veću rezoluciju gdje URL to dopušta. */
    fun bestThumb(thumbs: JsonElement?): String? {
        val list = thumbs.list()
        if (list.isEmpty()) return null
        val best = list.maxByOrNull { (it["width"].str()?.toIntOrNull() ?: 0) } ?: list.last()
        return upgradeThumb(best["url"].str())
    }

    fun upgradeThumb(url: String?): String? {
        if (url.isNullOrBlank()) return null
        var u = if (url.startsWith("//")) "https:$url" else url
        if (u.contains("googleusercontent.com") || u.contains("ggpht.com")) {
            u = u.replace(Regex("""=w\d+-h\d+[^/]*$"""), "=w544-h544-l90-rj")
                .replace(Regex("""=s\d+[^/]*$"""), "=s544")
        }
        return u
    }

    fun musicVideoType(el: JsonElement?): String? = el.findFirst("musicVideoType").str()

    fun kindOf(videoType: String?): TrackKind = when (videoType) {
        null -> TrackKind.UNKNOWN
        "MUSIC_VIDEO_TYPE_ATV" -> TrackKind.SONG
        else -> TrackKind.VIDEO
    }

    private fun isPodcast(videoType: String?) = videoType == "MUSIC_VIDEO_TYPE_PODCAST_EPISODE"

    private fun browseOf(endpoint: JsonElement?): Pair<String, String?>? {
        val b = endpoint["browseEndpoint"] ?: return null
        val id = b["browseId"].str() ?: return null
        val pt = b["browseEndpointContextSupportedConfigs"]["browseEndpointContextMusicConfig"]["pageType"].str()
        return id to pt
    }

    // ------------------------------------------------------------ podnaslov

    data class Subtitle(
        val artists: List<ArtistRef>,
        val album: AlbumRef?,
        val durationSec: Int?,
        val year: String?,
        val plain: String,
    )

    fun parseSubtitle(runs: List<JsonElement>): Subtitle {
        val artists = mutableListOf<ArtistRef>()
        var album: AlbumRef? = null
        var duration: Int? = null
        var year: String? = null

        val segments = mutableListOf<StringBuilder>()
        var cur = StringBuilder()
        segments.add(cur)

        for (run in runs) {
            val text = run["text"].str() ?: continue
            if (text.trim() == "•") {
                cur = StringBuilder(); segments.add(cur); continue
            }
            val b = browseOf(run["navigationEndpoint"])
            when (b?.second) {
                PT_ARTIST, PT_USER_CHANNEL -> artists.add(ArtistRef(text.trim(), b.first))
                PT_ALBUM -> album = AlbumRef(text.trim(), b.first)
                else -> {}
            }
            cur.append(text)
        }

        val segs = segments.map { it.toString().trim() }.filter { it.isNotEmpty() }
        val leftovers = mutableListOf<String>()
        for (s in segs) {
            when {
                parseDuration(s) != null -> duration = parseDuration(s)
                YEAR.matches(s) -> year = s
                VIEWS.containsMatchIn(s) -> {}
                s.lowercase() in TYPE_WORDS -> {}
                else -> leftovers.add(s)
            }
        }
        if (artists.isEmpty() && leftovers.isNotEmpty()) {
            // nema poveznica (npr. korisnički video) -> prvi preostali segment je izvođač/kanal
            val first = leftovers.first()
            if (album == null || first != album?.name) artists.add(ArtistRef(first))
        }
        return Subtitle(artists, album, duration, year, segs.joinToString(" • "))
    }

    // ------------------------------------------------------------ stavke

    fun parseRenderer(key: String, r: JsonElement, ctx: Ctx = Ctx()): MusicItem? = when (key) {
        "musicResponsiveListItemRenderer" -> parseResponsive(r, ctx)
        "musicTwoRowItemRenderer" -> parseTwoRow(r)
        "playlistPanelVideoRenderer" -> parsePanelVideo(r)
        else -> null
    }

    fun parseResponsive(r: JsonElement, ctx: Ctx = Ctx()): MusicItem? {
        val cols = r["flexColumns"].list()
        if (cols.isEmpty()) return null
        val col0 = cols[0]["musicResponsiveListItemFlexColumnRenderer"]["text"]
        val title = col0.text().trim()
        if (title.isEmpty()) return null

        val subRuns = cols.drop(1).flatMap { c ->
            val runs = c["musicResponsiveListItemFlexColumnRenderer"]["text"].runs()
            // stupci su odvojeni, pa između njih umećemo separator
            if (runs.isEmpty()) emptyList() else runs + listOf(SEPARATOR)
        }
        val sub = parseSubtitle(subRuns)
        val thumb = bestThumb(r["thumbnail"]["musicThumbnailRenderer"]["thumbnail"]["thumbnails"]) ?: ctx.thumbnail
        val browse = browseOf(r["navigationEndpoint"])

        val videoId = r["playlistItemData"]["videoId"].str()
            ?: col0.runs().firstOrNull()?.get("navigationEndpoint")?.get("watchEndpoint")?.get("videoId").str()
            ?: r["overlay"]["musicItemThumbnailOverlayRenderer"]["content"]["musicPlayButtonRenderer"]["playNavigationEndpoint"]["watchEndpoint"]["videoId"].str()

        if (browse != null && browse.second != null) {
            return when (browse.second) {
                PT_ARTIST, PT_USER_CHANNEL -> ArtistItem(browse.first, title, thumb, sub.plain.ifBlank { null })
                PT_ALBUM -> AlbumItem(browse.first, title, sub.artists, sub.year, thumb, sub.plain.ifBlank { null })
                PT_PLAYLIST -> PlaylistItem(browse.first, title, sub.plain.ifBlank { null }, thumb)
                else -> null
            }
        }
        if (videoId == null) return null

        val vt = musicVideoType(r)
        if (isPodcast(vt)) return null
        val fixed = r["fixedColumns"][0]["musicResponsiveListItemFixedColumnRenderer"]["text"].text()
        return Track(
            videoId = videoId,
            title = title,
            artists = sub.artists.ifEmpty { ctx.artists },
            album = sub.album ?: ctx.album,
            durationSec = parseDuration(fixed) ?: sub.durationSec,
            thumbnail = thumb ?: ytThumb(videoId),
            kind = kindOf(vt),
        )
    }

    fun parseTwoRow(r: JsonElement): MusicItem? {
        val title = r["title"].text().trim()
        if (title.isEmpty()) return null
        val sub = parseSubtitle(r["subtitle"].runs())
        val thumb = bestThumb(r["thumbnailRenderer"]["musicThumbnailRenderer"]["thumbnail"]["thumbnails"])
        val nav = r["navigationEndpoint"]
        val browse = browseOf(nav)
        if (browse != null) {
            return when (browse.second) {
                PT_ARTIST, PT_USER_CHANNEL -> ArtistItem(browse.first, title, thumb, sub.plain.ifBlank { null })
                PT_ALBUM -> AlbumItem(browse.first, title, sub.artists, sub.year, thumb, sub.plain.ifBlank { null })
                PT_PLAYLIST -> PlaylistItem(browse.first, title, sub.plain.ifBlank { null }, thumb)
                else -> if (browse.first.startsWith("VL")) PlaylistItem(browse.first, title, sub.plain.ifBlank { null }, thumb) else null
            }
        }
        val videoId = nav["watchEndpoint"]["videoId"].str() ?: return null
        val vt = musicVideoType(nav)
        if (isPodcast(vt)) return null
        return Track(videoId, title, sub.artists, sub.album, sub.durationSec, thumb ?: ytThumb(videoId), kindOf(vt))
    }

    fun parsePanelVideo(r: JsonElement): Track? {
        val videoId = r["videoId"].str() ?: r["navigationEndpoint"]["watchEndpoint"]["videoId"].str() ?: return null
        val title = r["title"].text().trim().ifEmpty { return null }
        val runs = r["longBylineText"].runs().ifEmpty { r["shortBylineText"].runs() }
        val sub = parseSubtitle(runs)
        val vt = musicVideoType(r["navigationEndpoint"]) ?: musicVideoType(r)
        if (isPodcast(vt)) return null
        return Track(
            videoId = videoId,
            title = title,
            artists = sub.artists,
            album = sub.album,
            durationSec = parseDuration(r["lengthText"].text()) ?: sub.durationSec,
            thumbnail = bestThumb(r["thumbnail"]["thumbnails"]) ?: ytThumb(videoId),
            kind = kindOf(vt),
        )
    }

    fun ytThumb(videoId: String) = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

    private val SEPARATOR: JsonElement = JsonObject(mapOf("text" to kotlinx.serialization.json.JsonPrimitive(" • ")))

    // ------------------------------------------------------------ sekcije

    fun parseSections(root: JsonElement?, ctx: Ctx = Ctx()): List<Section> {
        val out = mutableListOf<Section>()
        walkShelves(root, ctx, out)
        return out.filter { it.items.isNotEmpty() }
    }

    private fun walkShelves(el: JsonElement?, ctx: Ctx, out: MutableList<Section>) {
        when (el) {
            is JsonObject -> for ((k, v) in el) {
                if (k in SHELF_KEYS) parseShelf(k, v, ctx)?.let { out.add(it) } else walkShelves(v, ctx, out)
            }
            is kotlinx.serialization.json.JsonArray -> for (v in el) walkShelves(v, ctx, out)
            else -> {}
        }
    }

    private fun itemsOf(list: List<JsonElement>, ctx: Ctx): List<MusicItem> = list.mapNotNull { wrapper ->
        val obj = wrapper as? JsonObject ?: return@mapNotNull null
        val (k, v) = obj.entries.firstOrNull() ?: return@mapNotNull null
        parseRenderer(k, v, ctx)
    }

    private fun parseShelf(key: String, s: JsonElement, ctx: Ctx): Section? = when (key) {
        "musicCarouselShelfRenderer" -> {
            val h = s["header"]["musicCarouselShelfBasicHeaderRenderer"]
            val more = browseOf(h["moreContentButton"]["buttonRenderer"]["navigationEndpoint"])
                ?: browseOf(h["title"].runs().firstOrNull()?.get("navigationEndpoint"))
            val moreParams = h["moreContentButton"]["buttonRenderer"]["navigationEndpoint"]["browseEndpoint"]["params"].str()
                ?: h["title"].runs().firstOrNull()?.get("navigationEndpoint")?.get("browseEndpoint")?.get("params").str()
            Section(h["title"].text(), itemsOf(s["contents"].list(), ctx), more?.let { MoreLink(it.first, moreParams) })
        }
        "musicShelfRenderer" -> {
            val more = browseOf(s["bottomEndpoint"])
            Section(
                s["title"].text(),
                itemsOf(s["contents"].list(), ctx),
                more?.let { MoreLink(it.first, s["bottomEndpoint"]["browseEndpoint"]["params"].str()) },
            )
        }
        "musicPlaylistShelfRenderer" -> Section("", itemsOf(s["contents"].list(), ctx))
        "gridRenderer" -> Section(
            s["header"]["gridHeaderRenderer"]["title"].text(),
            itemsOf(s["items"].list(), ctx),
        )
        "musicCardShelfRenderer" -> {
            val top = parseCard(s)
            Section("Najbolji rezultat", listOfNotNull(top) + itemsOf(s["contents"].list(), ctx))
        }
        else -> null
    }

    /** "Najbolji rezultat" u pretrazi. */
    private fun parseCard(s: JsonElement): MusicItem? {
        val titleRun = s["title"].runs().firstOrNull() ?: return null
        val title = titleRun["text"].str() ?: return null
        val nav = titleRun["navigationEndpoint"]
        val thumb = bestThumb(s["thumbnail"]["musicThumbnailRenderer"]["thumbnail"]["thumbnails"])
        val sub = parseSubtitle(s["subtitle"].runs())
        browseOf(nav)?.let { b ->
            return when (b.second) {
                PT_ARTIST, PT_USER_CHANNEL -> ArtistItem(b.first, title, thumb, sub.plain)
                PT_ALBUM -> AlbumItem(b.first, title, sub.artists, sub.year, thumb, sub.plain)
                PT_PLAYLIST -> PlaylistItem(b.first, title, sub.plain, thumb)
                else -> null
            }
        }
        val videoId = nav["watchEndpoint"]["videoId"].str() ?: return null
        val vt = musicVideoType(nav)
        if (isPodcast(vt)) return null
        return Track(videoId, title, sub.artists, sub.album, sub.durationSec, thumb ?: ytThumb(videoId), kindOf(vt))
    }

    // ------------------------------------------------------------ zaglavlje stranice

    private val HEADER_KEYS = listOf(
        "musicResponsiveHeaderRenderer",
        "musicImmersiveHeaderRenderer",
        "musicVisualHeaderRenderer",
        "musicDetailHeaderRenderer",
        "musicEditablePlaylistDetailHeaderRenderer",
    )

    fun parseHeader(root: JsonElement?): PageHeader? {
        for (k in HEADER_KEYS) {
            var h = root.findFirst(k) ?: continue
            if (k == "musicEditablePlaylistDetailHeaderRenderer") {
                h = h["header"]["musicResponsiveHeaderRenderer"] ?: h["header"]["musicDetailHeaderRenderer"] ?: h
            }
            val title = h["title"].text().trim()
            if (title.isEmpty()) continue
            val strap = parseSubtitle(h["straplineTextOne"].runs())
            val sub = parseSubtitle(h["subtitle"].runs())
            val thumb = bestThumb(h["thumbnail"]["musicThumbnailRenderer"]["thumbnail"]["thumbnails"])
                ?: bestThumb(h["thumbnail"]["croppedSquareThumbnailRenderer"]["thumbnail"]["thumbnails"])
                ?: bestThumb(h.findFirst("thumbnails"))
            val desc = h["description"]["musicDescriptionShelfRenderer"]["description"].text().ifBlank { null }
                ?: h["description"].text().ifBlank { null }
            return PageHeader(
                title = title,
                subtitle = sub.plain.ifBlank { null },
                description = desc,
                thumbnail = thumb,
                artists = strap.artists.ifEmpty { sub.artists },
            )
        }
        return null
    }

    fun parsePage(root: JsonElement?, inheritForTracks: Boolean = false, browseId: String? = null): BrowsePage {
        val header = parseHeader(root)
        val ctx = if (inheritForTracks && header != null) {
            Ctx(
                artists = header.artists,
                album = if (browseId?.startsWith("MPRE") == true) AlbumRef(header.title, browseId) else null,
                thumbnail = header.thumbnail,
            )
        } else Ctx()
        return BrowsePage(header, parseSections(root, ctx))
    }

    // ------------------------------------------------------------ next / counterpart

    /** Jedna stavka iz "next" odgovora: glavna verzija i, ako postoji, druga verzija (pjesma <-> video). */
    data class NextEntry(val primary: Track, val counterpart: Track?)

    fun parseNext(root: JsonElement?): List<NextEntry> = parseNextPage(root).first

    /** Stavke "next" odgovora (prve stranice ili nastavka) i token za sljedeću stranicu radija. */
    fun parseNextPage(root: JsonElement?): Pair<List<NextEntry>, String?> {
        val panel = root["continuationContents"]["playlistPanelContinuation"]
            ?: root.findFirst("playlistPanelRenderer")
            ?: return emptyList<NextEntry>() to null
        val cont = panel["continuations"][0]
        val token = (cont["nextRadioContinuationData"] ?: cont["nextContinuationData"])["continuation"].str()
        return panelEntries(panel) to token
    }

    private fun panelEntries(panel: JsonElement): List<NextEntry> {
        return panel["contents"].list().mapNotNull { c ->
            val wrapper = c["playlistPanelVideoWrapperRenderer"]
            if (wrapper != null) {
                val primary = parsePanelVideo(wrapper["primaryRenderer"]["playlistPanelVideoRenderer"] ?: return@mapNotNull null)
                    ?: return@mapNotNull null
                val counter = wrapper["counterpart"].list().firstNotNullOfOrNull {
                    it["counterpartRenderer"]["playlistPanelVideoRenderer"]?.let(::parsePanelVideo)
                }
                NextEntry(primary, counter)
            } else {
                val v = c["playlistPanelVideoRenderer"] ?: return@mapNotNull null
                parsePanelVideo(v)?.let { NextEntry(it, null) }
            }
        }
    }

    // ------------------------------------------------------------ moods & genres

    fun parseMoodCategories(root: JsonElement?): List<GenreCategory> =
        root.findAll("musicNavigationButtonRenderer").mapNotNull { b ->
            val title = b["buttonText"].text().trim()
            val be = b["clickCommand"]["browseEndpoint"]
            val id = be["browseId"].str() ?: return@mapNotNull null
            if (title.isEmpty()) null else GenreCategory(title, id, be["params"].str())
        }

    /** Tekstualni prijedlozi iz "music/get_search_suggestions" (prva sekcija odgovora). */
    fun parseSuggestions(root: JsonElement?): List<String> =
        root["contents"][0].findAll("searchSuggestionRenderer")
            .mapNotNull { it["suggestion"].text().trim().takeIf { t -> t.isNotEmpty() } }
            .distinctBy { it.lowercase() }

    fun visitorData(root: JsonElement?): String? = root["responseContext"]["visitorData"].str()

    /** Naziv države koju je stranica ljestvica stvarno prikazala ("Serbia", "Global" …). */
    fun chartCountry(root: JsonElement?): String? =
        root.findFirst("musicSortFilterButtonRenderer")?.get("title")?.text()?.takeIf { it.isNotBlank() }
}
