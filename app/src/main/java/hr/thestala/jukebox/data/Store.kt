package hr.thestala.jukebox.data

import hr.thestala.jukebox.core.model.Station
import hr.thestala.jukebox.core.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.plus
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class PlayStat(val track: Track, val count: Int, val lastPlayed: Long)

@Serializable
data class LocalPlaylist(val id: Long, val name: String, val tracks: List<Track>, val created: Long)

@Serializable
data class AppSettings(
    val crossfadeSec: Int = 10,
    val autoContinue: Boolean = true,
    val chartCountry: String = "HR",
    /**
     * Adresa s koje se učitava YouTube player (referrer / "origin").
     * Prazno = adresa aplikacije (https://hr.thestala.jukebox). YouTube odbija player
     * koji se predstavlja kao youtube.com (greška 152), pa se to ne smije koristiti.
     */
    val playerOrigin: String = "",
    /** Bluetooth pojačalo (MAC adresa i naziv); prazno = nije odabrano */
    val btAmpAddress: String = "",
    val btAmpName: String = "",
    /** kad veza s pojačalom padne, spajaj se ponovno */
    val btAutoReconnect: Boolean = true,
    /** dok pojačalo nije spojeno, glazba stoji (nastavlja se kad se spoji) */
    val btPauseOnDisconnect: Boolean = true,
    /** pitanje "postavi kao početni zaslon" već je postavljeno */
    val homeAsked: Boolean = false,
    /** naziv boxa koji vidi tablet (Jukebox Ekran) */
    val boxName: String = "Jukebox",
    /** box objavljuje što svira tabletu na lokalnoj mreži */
    val tabletDisplay: Boolean = true,
)

@Serializable
data class RadioData(
    val favorites: List<Station> = emptyList(),
    val recent: List<Station> = emptyList(),
    /** 14 kućica "brzog izbora"; null = prazno */
    val quick: List<Station?> = List(QUICK_SLOTS) { null },
) {
    companion object { const val QUICK_SLOTS = 14 }
}

@Serializable
data class SavedQueueEntry(val track: Track, val auto: Boolean)

@Serializable
data class SavedQueue(val current: Track? = null, val entries: List<SavedQueueEntry> = emptyList())

@Serializable
data class SeenArtist(val browseId: String, val name: String, val thumbnail: String?, val lastSeen: Long)

/**
 * Trajna pohrana na samom boxu (male JSON datoteke). Svaka vrsta podataka je
 * StateFlow; promjene se zapisuju na disk s malim odmakom (debounce).
 */
@OptIn(FlowPreview::class)
class Store(private val dir: File, private val scope: CoroutineScope) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private inner class Persisted<T>(name: String, private val serializer: KSerializer<T>, default: T) {
        private val file = File(dir, "$name.json")
        val flow = MutableStateFlow(load() ?: default)

        private fun load(): T? = runCatching {
            if (file.exists()) json.decodeFromString(serializer, file.readText()) else null
        }.getOrNull()

        init {
            flow.drop(1).debounce(800).onEach { v ->
                runCatching {
                    val tmp = File(dir, "${file.name}.tmp")
                    tmp.writeText(json.encodeToString(serializer, v))
                    tmp.renameTo(file)
                }
            }.launchIn(scope + Dispatchers.IO)
        }
    }

    init {
        dir.mkdirs()
    }

    private val favoritesP = Persisted("favorites", ListSerializer(Track.serializer()), emptyList())
    private val historyP = Persisted("history", MapSerializer(String.serializer(), PlayStat.serializer()), emptyMap())
    private val playlistsP = Persisted("playlists", ListSerializer(LocalPlaylist.serializer()), emptyList())
    private val settingsP = Persisted("settings", AppSettings.serializer(), AppSettings())
    private val radioP = Persisted("radio", RadioData.serializer(), RadioData())
    private val queueP = Persisted("queue", SavedQueue.serializer(), SavedQueue())
    private val versionsP = Persisted("song_versions", MapSerializer(String.serializer(), Track.serializer()), emptyMap())
    private val artistsP = Persisted("artists_seen", MapSerializer(String.serializer(), SeenArtist.serializer()), emptyMap())
    private val artistImagesP = Persisted("artist_images", MapSerializer(String.serializer(), String.serializer()), emptyMap())
    /** videoId pjesme -> karaoke verzija (matrica) koja je provjereno svirala */
    private val karaokeP = Persisted("karaoke_versions", MapSerializer(String.serializer(), Track.serializer()), emptyMap())
    /** videoId koji svira -> pomak teksta u ms (+ = tekst kasni) */
    private val offsetsP = Persisted("lyrics_offsets", MapSerializer(String.serializer(), Int.serializer()), emptyMap())
    private val recentAlbumsP = Persisted("recent_albums", ListSerializer(hr.thestala.jukebox.core.model.AlbumItem.serializer()), emptyList())

    val favorites: StateFlow<List<Track>> get() = favoritesP.flow
    val history: StateFlow<Map<String, PlayStat>> get() = historyP.flow
    val playlists: StateFlow<List<LocalPlaylist>> get() = playlistsP.flow
    val settings: StateFlow<AppSettings> get() = settingsP.flow
    val radio: StateFlow<RadioData> get() = radioP.flow
    val savedQueue: StateFlow<SavedQueue> get() = queueP.flow
    val songVersions: StateFlow<Map<String, Track>> get() = versionsP.flow
    val artistsSeen: StateFlow<Map<String, SeenArtist>> get() = artistsP.flow
    /** browseId izvođača -> slika (za izvođače s popisa domaće scene) */
    val artistImages: StateFlow<Map<String, String>> get() = artistImagesP.flow
    val recentAlbums: StateFlow<List<hr.thestala.jukebox.core.model.AlbumItem>> get() = recentAlbumsP.flow
    val karaokeVersions: StateFlow<Map<String, Track>> get() = karaokeP.flow
    val lyricsOffsets: StateFlow<Map<String, Int>> get() = offsetsP.flow

    // ---------------------------------------------------------------- favoriti
    fun isFavorite(videoId: String) = favorites.value.any { it.videoId == videoId }

    fun toggleFavorite(t: Track) = favoritesP.flow.update { list ->
        if (list.any { it.videoId == t.videoId }) list.filterNot { it.videoId == t.videoId } else listOf(t) + list
    }

    // ---------------------------------------------------------------- povijest
    fun recordPlay(t: Track) = historyP.flow.update { m ->
        val old = m[t.videoId]
        m + (t.videoId to PlayStat(t, (old?.count ?: 0) + 1, System.currentTimeMillis()))
    }

    fun clearHistory() = historyP.flow.update { emptyMap() }

    // ---------------------------------------------------------------- playliste
    fun savePlaylist(name: String, tracks: List<Track>) = playlistsP.flow.update { list ->
        listOf(LocalPlaylist(System.currentTimeMillis(), name, tracks, System.currentTimeMillis())) + list
    }

    fun deletePlaylist(id: Long) = playlistsP.flow.update { list -> list.filterNot { it.id == id } }

    fun addToPlaylist(id: Long, t: Track) = playlistsP.flow.update { list ->
        list.map { if (it.id == id && it.tracks.none { x -> x.videoId == t.videoId }) it.copy(tracks = it.tracks + t) else it }
    }

    fun removeFromPlaylist(id: Long, videoId: String) = playlistsP.flow.update { list ->
        list.map { if (it.id == id) it.copy(tracks = it.tracks.filterNot { x -> x.videoId == videoId }) else it }
    }

    fun renamePlaylist(id: Long, name: String) = playlistsP.flow.update { list ->
        list.map { if (it.id == id) it.copy(name = name) else it }
    }

    // ---------------------------------------------------------------- postavke
    fun updateSettings(f: (AppSettings) -> AppSettings) = settingsP.flow.update(f)

    // ---------------------------------------------------------------- radio
    fun updateRadio(f: (RadioData) -> RadioData) = radioP.flow.update(f)

    fun toggleRadioFavorite(s: Station) = radioP.flow.update { r ->
        if (r.favorites.any { it.uuid == s.uuid }) r.copy(favorites = r.favorites.filterNot { it.uuid == s.uuid })
        else r.copy(favorites = listOf(s) + r.favorites)
    }

    fun addRecentStation(s: Station) = radioP.flow.update { r ->
        r.copy(recent = (listOf(s) + r.recent.filterNot { it.uuid == s.uuid }).take(40))
    }

    fun setQuickSlot(index: Int, s: Station?) = radioP.flow.update { r ->
        val q = r.quick.toMutableList()
        while (q.size < RadioData.QUICK_SLOTS) q.add(null)
        if (index in q.indices) q[index] = s
        r.copy(quick = q)
    }

    // ---------------------------------------------------------------- red čekanja
    fun saveQueue(q: SavedQueue) { queueP.flow.value = q }

    // ---------------------------------------------------------------- ostalo
    fun rememberSongVersion(videoId: String, t: Track) = versionsP.flow.update { m ->
        val next = m + (videoId to t)
        if (next.size > 3000) next.entries.drop(next.size - 3000).associate { it.key to it.value } else next
    }

    fun clearSongVersions() = versionsP.flow.update { emptyMap() }

    fun rememberKaraoke(songId: String, t: Track) = karaokeP.flow.update { m ->
        val next = m + (songId to t)
        if (next.size > 2000) next.entries.drop(next.size - 2000).associate { it.key to it.value } else next
    }

    fun forgetKaraoke(songId: String) = karaokeP.flow.update { it - songId }

    fun setLyricsOffset(videoId: String, ms: Int) = offsetsP.flow.update { m ->
        if (ms == 0) m - videoId else m + (videoId to ms)
    }

    fun rememberArtist(browseId: String, name: String, thumbnail: String?) = artistsP.flow.update { m ->
        m + (browseId to SeenArtist(browseId, name, thumbnail ?: m[browseId]?.thumbnail, System.currentTimeMillis()))
    }

    fun rememberArtistImage(browseId: String, url: String) = artistImagesP.flow.update { it + (browseId to url) }

    fun rememberAlbum(a: hr.thestala.jukebox.core.model.AlbumItem) = recentAlbumsP.flow.update { list ->
        (listOf(a) + list.filterNot { it.browseId == a.browseId }).take(30)
    }
}
