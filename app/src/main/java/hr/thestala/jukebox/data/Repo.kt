package hr.thestala.jukebox.data

import hr.thestala.jukebox.core.model.AlbumItem
import hr.thestala.jukebox.core.model.ArtistItem
import hr.thestala.jukebox.core.model.BrowsePage
import hr.thestala.jukebox.core.model.Country
import hr.thestala.jukebox.core.model.PlaylistItem
import hr.thestala.jukebox.core.model.SearchResults
import hr.thestala.jukebox.core.model.Section
import hr.thestala.jukebox.core.model.Station
import hr.thestala.jukebox.core.model.Track
import hr.thestala.jukebox.core.radio.RadioBrowser
import hr.thestala.jukebox.core.yt.YtMusic
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Prazan rezultat (npr. top lista bez pjesama): ne pamti se, a ekran ga pokuša učitati
 * ponovno (često je to samo ispad mreže, npr. odmah nakon paljenja boxa).
 */
fun isEmptyResult(v: Any?): Boolean = when (v) {
    is Collection<*> -> v.isEmpty()
    is Map<*, *> -> v.isEmpty()
    is SearchResults -> v.isEmpty
    is BrowsePage -> v.sections.isEmpty()
    is Pair<*, *> -> (v.second as? Collection<*>)?.isEmpty() == true
    else -> false
}

/**
 * Sloj između ekrana i mreže: isto kao stari api/cache.php — odgovori se pamte
 * neko vrijeme, pa povratak na ekran ili ponovni klik na istog izvođača ne čeka mrežu.
 * Prazni rezultati i greške se NE pamte (da kratki ispad mreže ne ostane zapamćen).
 */
class Repo(val yt: YtMusic, val radio: RadioBrowser, val store: Store) {

    private class Entry(val time: Long, val value: Any)
    private val cache = ConcurrentHashMap<String, Entry>()

    private suspend fun <T : Any> cached(key: String, ttlMs: Long, block: suspend () -> T): T {
        val now = System.currentTimeMillis()
        cache[key]?.let { e ->
            if (now - e.time < ttlMs) {
                @Suppress("UNCHECKED_CAST")
                return e.value as T
            }
        }
        val v = block()
        if (!isEmptyResult(v)) cache[key] = Entry(now, v)
        return v
    }

    fun peek(key: String): Any? = cache[key]?.value

    fun clear() = cache.clear()

    /** Država čija se ljestvica učitava (za Hrvatsku i susjede YouTube nema ljestvicu -> Srbija). */
    private val country get() = ExYu.chartSource(store.settings.value.chartCountry)

    // ---------------------------------------------------------------- YouTube Music
    suspend fun search(q: String): SearchResults = cached("search:${q.lowercase()}", 20 * MIN) { yt.search(q) }

    /** Prijedlozi dok se tipka (npr. "zdravko col" -> "zdravko čolić"). */
    suspend fun suggestions(q: String): List<String> = cached("sugg:${q.lowercase()}", 30 * MIN) { yt.suggestions(q) }

    suspend fun topHits(): Pair<String, List<Track>> = cached("top:$country", 3 * HOUR) {
        val (title, tracks) = yt.topHits(country)
        val shown = if (country == ExYu.REGION_CHART) "Regija (ex-YU) · $title" else title
        shown to upgradeToSongs(tracks, 40)
    }

    /**
     * Ljestvice su često ljestvice spotova — prvih [limit] zamijeni verzijama "Pjesma"
     * (prikazuje se omot albuma, a pri puštanju ne treba ponovno tražiti).
     */
    private suspend fun upgradeToSongs(tracks: List<Track>, limit: Int): List<Track> = coroutineScope {
        val known = store.songVersions.value
        val sem = Semaphore(6)
        val head = tracks.take(limit).map { t ->
            async {
                if (t.isSong) return@async t
                known[t.videoId]?.let { return@async it }
                val r = withTimeoutOrNull(12_000) { sem.withPermit { runCatching { yt.preferSong(t) }.getOrNull() } }
                if (r != null) store.rememberSongVersion(t.videoId, r)
                r ?: t
            }
        }.awaitAll()
        (head + tracks.drop(limit)).distinctBy { it.videoId }
    }

    suspend fun artist(browseId: String): BrowsePage = cached("artist:$browseId", 6 * HOUR) {
        yt.artist(browseId).also { p ->
            p.header?.let { h -> store.rememberArtist(browseId, h.title, h.thumbnail) }
        }
    }

    suspend fun artistSongs(browseId: String): List<Track> = cached("artistsongs:$browseId", 6 * HOUR) {
        yt.artistAllSongs(artist(browseId))
    }

    /** Izvođač po imenu (kad iz pjesme znamo samo ime). */
    suspend fun artistByName(name: String): ArtistItem? = cached("artistbyname:${name.lowercase()}", 24 * HOUR) {
        listOfNotNull(yt.searchArtists(name).firstOrNull())
    }.firstOrNull()

    suspend fun album(browseId: String): BrowsePage = cached("album:$browseId", 24 * HOUR) { yt.album(browseId) }

    suspend fun playlist(browseId: String): BrowsePage = cached("playlist:$browseId", 3 * HOUR) { yt.playlist(browseId) }

    suspend fun genre(key: String, aliases: List<String>, query: String): List<Section> =
        cached("genre:$key", 6 * HOUR) { yt.genrePage(aliases, query) }

    suspend fun newReleases(): List<AlbumItem> = cached("newreleases", 6 * HOUR) {
        runCatching { yt.newReleases().sections.flatMap { it.items }.filterIsInstance<AlbumItem>() }.getOrDefault(emptyList())
            .ifEmpty { yt.searchAlbums("new album ${java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)}") }
            .distinctBy { it.browseId }
    }

    suspend fun chartArtists(): List<ArtistItem> = cached("chartartists:$country", 6 * HOUR) {
        runCatching { yt.charts(country) }.getOrNull()?.sections?.flatMap { it.items }?.filterIsInstance<ArtistItem>()
            ?.distinctBy { it.browseId }.orEmpty()
            .map { a -> a.copy(subtitle = a.subtitle?.let(::localizeCount)) }
    }

    /** "100K subscribers" -> "100K pretplatnika" */
    private fun localizeCount(s: String) = s
        .replace("monthly audience", "slušatelja mjesečno")
        .replace("subscribers", "pretplatnika")
        .replace("subscriber", "pretplatnik")

    private val imageTried = ConcurrentHashMap.newKeySet<String>()

    /**
     * Slike izvođača s popisa domaće scene: pretraga po imenu, uzima se samo
     * rezultat s točno tim kanalom. Pamti se na boxu, pa se traži samo jednom.
     */
    suspend fun resolveArtistImages(list: List<CuratedArtist>) = withContext(Dispatchers.Default) {
        val known = store.artistImages.value
        val seen = store.artistsSeen.value
        val sem = Semaphore(4)
        list.filter { it.browseId !in known && imageTried.add(it.browseId) }.map { a ->
            async {
                seen[a.browseId]?.thumbnail?.let { return@async store.rememberArtistImage(a.browseId, it) }
                val hit = sem.withPermit {
                    runCatching { yt.searchArtists(a.query) }.getOrDefault(emptyList())
                        .firstOrNull { it.browseId == a.browseId }?.thumbnail
                }
                if (hit != null) store.rememberArtistImage(a.browseId, hit) else imageTried.remove(a.browseId)
            }
        }.awaitAll()
        Unit
    }

    suspend fun featuredPlaylists(): List<PlaylistItem> = cached("featuredpl", 12 * HOUR) {
        yt.searchPlaylists("top hits").take(12)
    }

    // ---------------------------------------------------------------- radio
    suspend fun stations(key: String): List<Station> = cached("radio:$key", 30 * MIN) {
        when {
            key == "top" -> radio.topVote(80)
            key == "popular" -> radio.topClick(80)
            key.startsWith("tag:") -> radio.byTag(key.removePrefix("tag:"))
            key.startsWith("country:") -> radio.byCountry(key.removePrefix("country:"))
            key.startsWith("search:") -> radio.search(key.removePrefix("search:"))
            else -> emptyList()
        }
    }

    suspend fun countries(): List<Country> = cached("radio:countries", 24 * HOUR) { radio.countries() }

    companion object {
        const val MIN = 60_000L
        const val HOUR = 60 * MIN
    }
}
