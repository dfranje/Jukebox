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
        for (c in listOf(country, "ZZ").distinct()) {
            val page = runCatching { charts(c) }.getOrNull() ?: continue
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
                val tracks = runCatching { playlist(p.browseId).allTracks }.getOrDefault(emptyList())
                if (tracks.isNotEmpty()) return p.title to tracks
            }
            // ljestvica može imati pjesme i izravno
            if (page.allTracks.isNotEmpty()) return "Top ljestvica" to page.allTracks
        }
        // zadnja linija obrane: pretraga
        val fallback = searchSongs("top hits ${java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)}")
            .ifEmpty { searchVideos("top hits") }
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

    /** Automatski nastavak (kao "radio" na YouTube Musicu), s pjesmama umjesto spotova gdje postoje. */
    suspend fun autoMix(seed: Track, exclude: Set<String>, limit: Int = 15): List<Track> {
        val raw = runCatching {
            YtParser.parseNext(api.next(seed.videoId, playlistId = "RDAMVM" + seed.videoId, songConfig = seed.isSong))
        }.getOrDefault(emptyList())
        val out = mutableListOf<Track>()
        val seen = HashSet(exclude)
        seen.add(seed.videoId)
        for (e in raw) {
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
            if (out.size >= limit) break
        }
        return out
    }

    // ------------------------------------------------------------ karaoke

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

    /**
     * Karaoke verzije (matrice) pjesme, najbolja prva. Traže se videi s "karaoke"
     * (najčešće imaju tekst u slici), pa matrice i instrumentali. Isključuje obrade na
     * klaviru/gitari, ubrzane verzije i "lyrics" videe (oni imaju vokal).
     */
    suspend fun karaokeVersions(song: Track): List<Track> = coroutineScope {
        val (rawTitle, artistFromTitle) = splitArtistTitle(song.title)
        val title = cleanSongTitle(rawTitle)
        val artist = song.artists.firstOrNull()?.name ?: artistFromTitle ?: ""
        val first = listOf(
            async { searchVideos("$artist $title karaoke".trim()) },
            async { searchVideos("$title matrica") },
        )
        var cands = first.flatMap { it.await() }
        if (rankKaraoke(song, title, artist, cands).size < 2) {
            cands = cands + searchSongs("$artist $title instrumental".trim()) + searchVideos("$artist $title instrumental".trim())
        }
        rankKaraoke(song, title, artist, cands)
    }

    private fun rankKaraoke(song: Track, title: String, artist: String, cands: List<Track>): List<Track> {
        val tWords = norm(title).split(' ').filter { it.length >= 2 }
        if (tWords.isEmpty()) return emptyList()
        val aKey = norm(artist).replace(" ", "")
        val aWords = norm(artist).split(' ').filter { it.length >= 3 }
        val scored = cands.distinctBy { it.videoId }.mapIndexedNotNull { rank, c ->
            if (c.videoId == song.videoId) return@mapIndexedNotNull null
            val n = norm(c.title + " " + c.artistText)
            val words = n.split(' ').toSet()
            val kind = when {
                "karaoke" in n -> 3
                "matrica" in n || "matrice" in n || "bez vokala" in n || "backing track" in n || "playback" in n -> 2
                "instrumental" in n || "instrumentalna" in n -> 2
                else -> return@mapIndexedNotNull null
            }
            if (KARAOKE_BAD.any { it in n }) return@mapIndexedNotNull null
            val hit = tWords.count { it in words }
            if (hit < tWords.size && !(tWords.size >= 4 && hit * 4 >= tWords.size * 3)) return@mapIndexedNotNull null
            var score = kind * 10 - rank
            if (aKey.isNotEmpty() && (n.replace(" ", "").contains(aKey) || aWords.any { it in words })) score += 15
            if (KARAOKE_WEAK.any { it in n }) score -= 25
            if (" live" in " $n" || "uzivo" in n) score -= 10
            val d1 = song.durationSec
            val d2 = c.durationSec
            if (d1 != null && d2 != null && d1 > 0 && d2 > 0) {
                val diff = kotlin.math.abs(d1 - d2)
                if (diff > 45 && diff > d1 / 4) return@mapIndexedNotNull null
                score += when {
                    diff <= 6 -> 20
                    diff <= 15 -> 10
                    diff <= 30 -> 0
                    else -> -10
                }
            }
            c.copy(kind = TrackKind.VIDEO) to score
        }
        return scored.sortedByDescending { it.second }.map { it.first }
    }

    // ------------------------------------------------------------ usporedba naslova

    companion object {
        private val NOISE = Regex(
            """[(\[]\s*(official|officiel|oficial|music|lyric|lyrics|audio|video|videoclip|video ?spot|spot|hd|hq|4k|visuali[sz]er|remaster(ed)?|explicit|clean|tekst|with lyrics|full|original)[^)\]]*[)\]]""",
            RegexOption.IGNORE_CASE,
        )
        private val FEAT = Regex("""\s*[(\[]?\s*(ft\.?|feat\.?|featuring)\s+[^)\]]*[)\]]?""", RegexOption.IGNORE_CASE)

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

        /** Naslov pjesme bez "(feat …)", "(Official Video)" i sl. (za traženje teksta i matrica). */
        fun cleanSongTitle(s: String): String =
            FEAT.replace(NOISE.replace(s, ""), "").replace(Regex("""\s*[(\[][^)\]]*[)\]]"""), "").trim().ifBlank { s.trim() }

        /** Riječi zbog kojih "karaoke" video nije prava matrica (ili ima vokal). */
        private val KARAOKE_BAD = listOf(
            "speed up", "sped up", "slowed", "nightcore", "reverb", "8d audio", "tutorial", "synthesia",
            "lesson", "akordi", "chords", "reakcija", "reaction", "1hour", "1 hour", "mix 20", "hitovi",
        )
        private val KARAOKE_WEAK = listOf("piano", "klavir", "guitar", "gitara", "cover", "violin", "sax", "harmonika", "remix")

        /** Je li kandidat ista pjesma kao original (naslov + izvođač)? */
        fun matches(original: Track, cand: Track, strictLive: Boolean = true): Boolean {
            val (oTitle, oArtistFromTitle) = splitArtistTitle(original.title)
            val ot = normTitle(oTitle)
            val ct = normTitle(splitArtistTitle(cand.title).first)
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
            val cArtists = cand.artists.map { norm(it.name).replace(" ", "") }
            return cArtists.any { c -> oArtists.any { o -> c == o || c.contains(o) || o.contains(c) } }
        }
    }
}
