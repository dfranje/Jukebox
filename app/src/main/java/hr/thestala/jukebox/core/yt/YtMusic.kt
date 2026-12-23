package hr.thestala.jukebox.core.yt

import hr.thestala.jukebox.core.model.AlbumItem
import hr.thestala.jukebox.core.model.ArtistItem
import hr.thestala.jukebox.core.model.BrowsePage
import hr.thestala.jukebox.core.model.GenreCategory
import hr.thestala.jukebox.core.model.MusicItem
import hr.thestala.jukebox.core.model.PlaylistItem
import hr.thestala.jukebox.core.model.SearchResults
import hr.thestala.jukebox.core.model.Section
import hr.thestala.jukebox.core.model.Track
import hr.thestala.jukebox.core.model.TrackKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

/**
 * Sve što aplikacija treba od YouTube Musica, na jednom mjestu.
 *
 * Pravilo "prvo Pjesma, pa tek onda video" provodi se ovdje:
 *  - pretraga vraća pjesme odvojeno od videa (UI prikazuje pjesme prve)
 *  - [preferSong] za bilo koji video pronalazi "Pjesma" verziju iste snimke
 *    (YouTube Music je zna izravno — "counterpart"; ako je nema, tražimo je)
 *  - [autoMix] (automatski nastavak) uzima pjesme umjesto spotova gdje postoje
 */
class YtMusic(val api: InnerTube) {

    /** videoId videa -> videoId pjesme (ili isti videoId ako pjesme nema). Puni se izvana iz trajne pohrane. */
    val songVersionCache = ConcurrentHashMap<String, Track>()

    // ------------------------------------------------------------ pretraga

    private suspend fun searchFiltered(q: String, params: String): List<MusicItem> =
        runCatching { YtParser.parseSections(api.search(q, params)).flatMap { it.items } }.getOrDefault(emptyList())

    suspend fun searchSongs(q: String): List<Track> =
        searchFiltered(q, InnerTube.P_SONGS).filterIsInstance<Track>()

    suspend fun searchVideos(q: String): List<Track> =
        searchFiltered(q, InnerTube.P_VIDEOS).filterIsInstance<Track>()

    suspend fun searchArtists(q: String): List<ArtistItem> =
        searchFiltered(q, InnerTube.P_ARTISTS).filterIsInstance<ArtistItem>()

    suspend fun searchAlbums(q: String): List<AlbumItem> =
        searchFiltered(q, InnerTube.P_ALBUMS).filterIsInstance<AlbumItem>()

    suspend fun searchPlaylists(q: String): List<PlaylistItem> {
        val featured = searchFiltered(q, InnerTube.P_FEATURED_PLAYLISTS).filterIsInstance<PlaylistItem>()
        if (featured.isNotEmpty()) return featured
        return searchFiltered(q, InnerTube.P_COMMUNITY_PLAYLISTS).filterIsInstance<PlaylistItem>()
    }

    /** Nefiltrirana pretraga — rezerva ako filtri ne vrate ništa (npr. regija bez kataloga). */
    private suspend fun searchMixed(q: String): List<MusicItem> =
        runCatching { YtParser.parseSections(api.search(q)).flatMap { it.items } }.getOrDefault(emptyList())

    suspend fun suggestions(q: String): List<String> =
        YtParser.parseSuggestions(api.searchSuggestions(q))

    suspend fun search(q: String): SearchResults = coroutineScope {
        val songs = async { searchSongs(q) }
        val videos = async { searchVideos(q) }
        val artists = async { searchArtists(q) }
        val albums = async { searchAlbums(q) }
        val playlists = async { searchFiltered(q, InnerTube.P_COMMUNITY_PLAYLISTS).filterIsInstance<PlaylistItem>() }
        var r = SearchResults(
            songs = songs.await(),
            videos = videos.await().filter { it.kind != TrackKind.SONG },
            artists = artists.await(),
            albums = albums.await(),
            playlists = playlists.await(),
        )
        if (r.songs.isEmpty() && r.videos.isEmpty()) {
            val mixed = searchMixed(q)
            val tracks = mixed.filterIsInstance<Track>().distinctBy { it.videoId }
            r = r.copy(
                songs = tracks.filter { it.isSong },
                videos = tracks.filter { !it.isSong },
                artists = r.artists.ifEmpty { mixed.filterIsInstance<ArtistItem>().distinctBy { it.browseId } },
                albums = r.albums.ifEmpty { mixed.filterIsInstance<AlbumItem>().distinctBy { it.browseId } },
            )
        }
        r
    }

    // ------------------------------------------------------------ stranice

    suspend fun browse(browseId: String, params: String? = null): BrowsePage =
        YtParser.parsePage(api.browse(browseId, params), inheritForTracks = true, browseId = browseId)

    suspend fun artist(browseId: String): BrowsePage = browse(browseId)

    suspend fun album(browseId: String): BrowsePage = browse(browseId)

    suspend fun playlist(browseId: String): BrowsePage =
        browse(if (browseId.startsWith("VL")) browseId else "VL$browseId")

    /** Sve pjesme izvođača: ako stranica ima "Prikaži sve" za pjesme, učitaj cijeli popis. */
    suspend fun artistAllSongs(page: BrowsePage): List<Track> {
        val songSection = page.sections.firstOrNull { s -> s.tracks.isNotEmpty() && s.tracks.size == s.items.size }
        val more = songSection?.more
        if (more != null && more.browseId.startsWith("VL")) {
            runCatching { playlist(more.browseId).allTracks }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        return songSection?.tracks ?: page.allTracks
    }

    /**
     * Ljestvice za državu. Za države bez ljestvice (npr. HR) YouTube tiho vrati
     * globalnu — tada se baca greška, da se umjesto Indije i Latinske Amerike
     * ne prikaže "popularno u Hrvatskoj".
     */
    suspend fun charts(country: String): BrowsePage {
        val raw = api.browse("FEmusic_charts", formCountry = country)
        if (country != "ZZ") {
            val selected = YtParser.chartCountry(raw)
            if (selected != null && selected.equals("Global", ignoreCase = true)) {
                throw java.io.IOException("YouTube nema ljestvicu za $country")
            }
        }
        return YtParser.parsePage(raw)
    }

    suspend fun newReleases(): BrowsePage = browse("FEmusic_new_releases_albums")

    /**
     * Top hitovi: s ljestvica uzima najbolju playlistu (prednost "Top songs"),
     * pa vraća njezine pjesme. Ako za državu nema ljestvica, uzima globalne.
     */
    suspend fun topHits(country: String): Pair<String, List<Track>> {
        // zadnja greška mreže: ako se ništa ne nađe, javi nju (ekran tada sam pokuša ponovno),
        // a ne "nema top liste" — npr. odmah nakon paljenja boxa, dok internet još ne radi
        var error: Exception? = null
        suspend fun <T> attempt(block: suspend () -> T): T? = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e
            null
        }
        for (c in listOf(country, "ZZ").distinct()) {
            val page = attempt { charts(c) } ?: continue
            val playlists = page.sections.flatMap { it.items }.filterIsInstance<PlaylistItem>()
            val ranked = playlists.sortedBy { p ->
                val t = p.title.lowercase()
                when {
                    "song" in t -> 0
                    "top 100" in t && "video" in t -> 1
                    "daily" in t || "weekly" in t -> 2
                    "trending" in t -> 3
                    else -> 4
                }
            }
            for (p in ranked.take(3)) {
                val tracks = attempt { playlist(p.browseId).allTracks }.orEmpty()
                if (tracks.isNotEmpty()) return p.title to tracks
            }
            // ljestvica može imati pjesme i izravno
            if (page.allTracks.isNotEmpty()) return "Top ljestvica" to page.allTracks
        }
        // zadnja linija obrane: pretraga
        val fallback = searchSongs("top hits ${java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)}")
            .ifEmpty { searchVideos("top hits") }
        error?.let { if (fallback.isEmpty()) throw it }
        return "Top hitovi" to fallback
    }

    suspend fun moodCategories(): List<GenreCategory> =
        runCatching { YtParser.parseMoodCategories(api.browse("FEmusic_moods_and_genres")) }.getOrDefault(emptyList())

    /**
     * Stranica žanra: playliste iz "Moods & genres" (ako se kategorija može naći po imenu),
     * inače playliste pronađene pretragom.
     */
    suspend fun genrePage(aliases: List<String>, searchQuery: String): List<Section> {
        val cats = moodCategories()
        val cat = cats.firstOrNull { c -> aliases.any { a -> c.title.equals(a, ignoreCase = true) } }
            ?: cats.firstOrNull { c -> aliases.any { a -> c.title.contains(a, ignoreCase = true) } }
        if (cat != null) {
            val sections = runCatching { browse(cat.browseId, cat.params).sections }.getOrDefault(emptyList())
                .filter { s -> s.items.any { it is PlaylistItem || it is Track || it is AlbumItem } }
            if (sections.isNotEmpty()) return sections
        }
        val pls = searchPlaylists(searchQuery)
        if (pls.isNotEmpty()) return listOf(Section("Playliste", pls))
        val songs = searchSongs(searchQuery).ifEmpty { searchVideos(searchQuery) }
        return if (songs.isEmpty()) emptyList() else listOf(Section("Pjesme", songs))
    }

    // ------------------------------------------------------------ Pjesma umjesto videa

    /**
     * Za zadanu snimku vrati "Pjesma" verziju ako postoji.
     * 1) YouTube Music zna par pjesma <-> video ("counterpart") — najpouzdanije
     * 2) inače pretraži pjesme po naslovu i izvođaču i uzmi samo pravo podudaranje
     */
    suspend fun preferSong(track: Track): Track {
        if (track.isSong) return track
        songVersionCache[track.videoId]?.let { return it }

        var result: Track? = null
        val entries = runCatching { YtParser.parseNext(api.next(track.videoId)) }.getOrDefault(emptyList())
        val mine = entries.firstOrNull { it.primary.videoId == track.videoId || it.counterpart?.videoId == track.videoId }
            ?: entries.firstOrNull()
        if (mine != null) {
            val p = mine.primary
            val c = mine.counterpart
            result = when {
                p.isSong && p.videoId != track.videoId -> p
                c != null && c.isSong -> c
                p.videoId == track.videoId && p.isSong -> p
                else -> null
            }
            if (result == null && p.videoId == track.videoId && track.kind == TrackKind.UNKNOWN) {
                // sada barem znamo vrstu
                if (p.kind == TrackKind.SONG) result = p
            }
        }
        if (result == null) result = searchSongVersion(track)

        val final = result?.let { merge(it, track) } ?: track
        songVersionCache[track.videoId] = final
        return final
    }

    private fun merge(song: Track, original: Track): Track = song.copy(
        artists = song.artists.ifEmpty { original.artists },
        thumbnail = song.thumbnail ?: original.thumbnail,
        durationSec = song.durationSec ?: original.durationSec,
    )

    private suspend fun searchSongVersion(track: Track): Track? {
        val (title, artistFromTitle) = splitArtistTitle(track.title)
        val artist = track.artists.firstOrNull()?.name ?: artistFromTitle ?: ""
        val candidates = searchSongs("$title $artist".trim())
        return candidates.firstOrNull { matches(track, it) }
    }

    /** Druge izvedbe iste pjesme (za slučaj da je ugradnja zabranjena ili video ne radi). */
    suspend fun alternatives(track: Track, exclude: Set<String>): List<Track> {
        val (title, artistFromTitle) = splitArtistTitle(track.title)
        val artist = track.artists.firstOrNull()?.name ?: artistFromTitle ?: ""
        val q = "$title $artist".trim()
        val songs = searchSongs(q)
        val videos = searchVideos(q)
        return (songs + videos)
            .filter { it.videoId !in exclude && matches(track, it, strictLive = false) }
            .distinctBy { it.videoId }
    }

    /**
     * Spot iste snimke (za isječke na tabletu). Box obično svira "Pjesmu" (samo zvuk i
     * naslovnica). Redom: video s "Official video" u naslovu iz pretrage, pa spot koji
     * YouTube Music veže uz pjesmu ("counterpart", ponekad TV nastup ili kompilacija),
     * pa ostali pronađeni videi (lyric video zadnji, "Official Audio" nikad).
     */
    suspend fun musicVideo(track: Track): Track? {
        if (track.kind == TrackKind.VIDEO) return track
        val (title, artistFromTitle) = splitArtistTitle(track.title)
        val artist = track.artists.firstOrNull()?.name ?: artistFromTitle ?: ""
        // koncert, kompilacija ili "mix" su puno dulji od pjesme
        val song = track.durationSec
        fun plausible(v: Track): Boolean {
            val d = v.durationSec ?: return true
            return song == null || d in (song * 0.6 - 10).toInt()..(song * 1.8 + 60).toInt()
        }
        val found = searchVideos("$title $artist".trim())
            .filter { it.kind == TrackKind.VIDEO && matches(track, it) && !STILL_VIDEO.containsMatchIn(it.title) && plausible(it) }
        found.firstOrNull { OFFICIAL_VIDEO.containsMatchIn(it.title) }?.let { return it }

        val entries = runCatching { YtParser.parseNext(api.next(track.videoId)) }.getOrDefault(emptyList())
        val mine = entries.firstOrNull { it.primary.videoId == track.videoId || it.counterpart?.videoId == track.videoId }
        if (mine != null) {
            val p = mine.primary
            val c = mine.counterpart
            when {
                // nepoznata vrsta, a zapravo je video
                p.videoId == track.videoId && p.kind == TrackKind.VIDEO -> return p
                c != null && c.kind == TrackKind.VIDEO && c.videoId != track.videoId && plausible(c) -> return c
                p.kind == TrackKind.VIDEO && p.videoId != track.videoId && plausible(p) -> return p
            }
        }
        return found.firstOrNull { !LYRIC_VIDEO.containsMatchIn(it.title) } ?: found.firstOrNull()
    }

    /** Jedna stranica radija: pjesme (već s verzijom "Pjesma" gdje postoji) i token za sljedeću stranicu. */
    class RadioPage(val tracks: List<Track>, val continuation: String?)

    /**
     * Radio (kao na YouTube Musicu) od pjesme [seed]. Bez [continuation] vraća prvu
     * stranicu; s tokenom iz prethodne stranice vraća sljedeću stranicu istog radija,
     * pa se radio ne "odmiče" od početne pjesme kao kad bi se svaki put ponovno
     * pokretao od zadnje pjesme.
     */
    suspend fun radioPage(seed: Track, continuation: String? = null): RadioPage {
        val playlistId = "RDAMVM" + seed.videoId
        val (raw, next) = YtParser.parseNextPage(
            if (continuation == null) {
                api.next(seed.videoId, playlistId = playlistId, params = InnerTube.P_RADIO, songConfig = seed.isSong)
            } else {
                api.next(null, playlistId = playlistId, params = InnerTube.P_RADIO, continuation = continuation)
            },
        )
        val out = mutableListOf<Track>()
        val seen = HashSet<String>()
        for (e in raw) {
            // radio počinje samom pjesmom (često u drugoj verziji: spot <-> "Pjesma")
            if (e.primary.videoId == seed.videoId || e.counterpart?.videoId == seed.videoId) continue
            val chosen = when {
                e.primary.isSong -> e.primary
                e.counterpart?.isSong == true -> e.counterpart
                else -> e.primary
            }
            if (chosen.videoId in seen || e.primary.videoId in seen) continue
            if (e.primary.kind == TrackKind.VIDEO && e.counterpart == null) {
                songVersionCache.putIfAbsent(e.primary.videoId, e.primary)
            } else if (e.counterpart != null && chosen.videoId != e.primary.videoId) {
                songVersionCache.putIfAbsent(e.primary.videoId, chosen)
            }
            seen.add(chosen.videoId); seen.add(e.primary.videoId)
            out.add(chosen)
        }
        return RadioPage(out, next?.takeIf { it.isNotBlank() && it != continuation })
    }

    /** Prva stranica radija od [seed], bez pjesama iz [exclude]. */
    suspend fun autoMix(seed: Track, exclude: Set<String>, limit: Int = 15): List<Track> =
        runCatching { radioPage(seed).tracks }.getOrDefault(emptyList())
            .filter { it.videoId != seed.videoId && it.videoId !in exclude }
            .take(limit)

    // ------------------------------------------------------------ tekst pjesme

    /** Tekst pjesme s YouTube Musica (kartica "Lyrics"; bez vremenskih oznaka). Vraća (tekst, izvor). */
    suspend fun lyrics(videoId: String): Pair<String, String?>? {
        val nx = api.next(videoId)
        val id = nx.findAll("browseEndpoint").firstNotNullOfOrNull { ep ->
            ep["browseId"].str()?.takeIf { it.startsWith("MPLY") }
        } ?: return null
        val shelf = api.browse(id).findFirst("musicDescriptionShelfRenderer") ?: return null
        val text = shelf["description"].text().trim().takeIf { it.isNotBlank() } ?: return null
        val source = shelf["footer"].text().removePrefix("Source:").trim().takeIf { it.isNotBlank() }
        return text to source
    }

    // ------------------------------------------------------------ usporedba naslova

    companion object {
        private val NOISE = Regex(
            """[(\[]\s*(official|officiel|oficial|music|lyric|lyrics|audio|video|videoclip|video ?spot|spot|hd|hq|4k|visuali[sz]er|remaster(ed)?|explicit|clean|tekst|with lyrics|full|original)[^)\]]*[)\]]""",
            RegexOption.IGNORE_CASE,
        )
        private val FEAT = Regex("""\s*[(\[]?\s*(ft\.?|feat\.?|featuring)\s+[^)\]]*[)\]]?""", RegexOption.IGNORE_CASE)
        /** video koji je samo slika (zvuk pjesme uz naslovnicu) */
        private val STILL_VIDEO = Regex("""\b(audio|visuali[sz]er|cover art|static)\b""", RegexOption.IGNORE_CASE)
        private val LYRIC_VIDEO = Regex("""\b(lyrics?|tekst)\b""", RegexOption.IGNORE_CASE)
        private val OFFICIAL_VIDEO = Regex("""\b(official\s+(music\s+)?video|video\s*spot|videospot|spot)\b""", RegexOption.IGNORE_CASE)

        fun splitArtistTitle(title: String): Pair<String, String?> {
            val clean = NOISE.replace(title, "").trim()
            val parts = clean.split(" - ", " – ", " — ", limit = 2)
            return if (parts.size == 2) parts[1].trim() to parts[0].trim() else clean to null
        }

        fun norm(s: String): String {
            val noAccents = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
                .replace(Regex("""\p{Mn}+"""), "")
                .replace("đ", "d")
            return noAccents.replace(Regex("""[^a-z0-9 ]"""), " ").replace(Regex("""\s+"""), " ").trim()
        }

        fun normTitle(s: String): String = norm(FEAT.replace(NOISE.replace(s, ""), ""))

        /** Naslov pjesme bez "(feat …)", "(Official Video)" i sl. (za traženje teksta). */
        fun cleanSongTitle(s: String): String =
            FEAT.replace(NOISE.replace(s, ""), "").replace(Regex("""\s*[(\[][^)\]]*[)\]]"""), "").trim().ifBlank { s.trim() }

        /** Je li kandidat ista pjesma kao original (naslov + izvođač)? */
        fun matches(original: Track, cand: Track, strictLive: Boolean = true): Boolean {
            val (oTitle, oArtistFromTitle) = splitArtistTitle(original.title)
            val ot = normTitle(oTitle)
            var ct = normTitle(splitArtistTitle(cand.title).first)
            // "IZVOĐAČ PJESMA" bez crtice (npr. "HLADNO PIVO Ezoterija")
            for (a in original.artists.map { norm(it.name) } + listOfNotNull(oArtistFromTitle?.let(::norm))) {
                if (a.isNotEmpty() && ct.startsWith("$a ") && !ot.startsWith("$a ")) {
                    ct = ct.removePrefix("$a ").trim()
                    break
                }
            }
            if (ot.isEmpty() || ct.isEmpty()) return false
            val titleOk = ot == ct || (ot.length >= 4 && (ct.startsWith(ot) || ot.startsWith(ct)))
            if (!titleOk) return false
            if (strictLive) {
                val oLive = " live" in " $ot" || "uzivo" in ot
                val cLive = " live" in " $ct" || "uzivo" in ct
                if (oLive != cLive) return false
            }
            val oArtists = (original.artists.map { norm(it.name) } + listOfNotNull(oArtistFromTitle?.let(::norm)))
                .map { it.removeSuffix(" topic").removeSuffix(" vevo").replace(" ", "") }
                .filter { it.isNotEmpty() }
            if (oArtists.isEmpty()) return true
            // video često objavi kanal izdavača (npr. "Hit Records"): izvođač je onda u naslovu "IZVOĐAČ - PJESMA"
            val cArtists = (cand.artists.map { it.name } + listOfNotNull(splitArtistTitle(cand.title).second))
                .map { norm(it).replace(" ", "") }
                .filter { it.isNotEmpty() }
            return cArtists.any { c -> oArtists.any { o -> c == o || c.contains(o) || o.contains(c) } }
        }
    }
}
