package hr.thestala.jukebox.core.model

import kotlinx.serialization.Serializable

/** Referenca na izvođača (ime + YouTube Music browseId ako ga znamo). */
@Serializable
data class ArtistRef(val name: String, val browseId: String? = null)

@Serializable
data class AlbumRef(val name: String, val browseId: String? = null)

/**
 * Vrsta snimke prema YouTube Musicu.
 *  SONG  = "Pjesma" (Art Track, službena studijska/radio verzija, samo zvuk)
 *  VIDEO = službeni spot (OMV) ili korisnički video (UGC)
 */
@Serializable
enum class TrackKind { SONG, VIDEO, UNKNOWN }

sealed interface MusicItem {
    val title: String
    val thumbnail: String?
}

@Serializable
data class Track(
    val videoId: String,
    override val title: String,
    val artists: List<ArtistRef> = emptyList(),
    val album: AlbumRef? = null,
    val durationSec: Int? = null,
    override val thumbnail: String? = null,
    val kind: TrackKind = TrackKind.UNKNOWN,
) : MusicItem {
    val artistText: String get() = artists.joinToString(", ") { it.name }
    val isSong: Boolean get() = kind == TrackKind.SONG
}

@Serializable
data class ArtistItem(
    val browseId: String,
    override val title: String,
    override val thumbnail: String? = null,
    val subtitle: String? = null,
) : MusicItem

@Serializable
data class AlbumItem(
    val browseId: String,
    override val title: String,
    val artists: List<ArtistRef> = emptyList(),
    val year: String? = null,
    override val thumbnail: String? = null,
    val subtitle: String? = null,
) : MusicItem {
    val artistText: String get() = artists.joinToString(", ") { it.name }
}

@Serializable
data class PlaylistItem(
    /** browseId oblika VL<playlistId> */
    val browseId: String,
    override val title: String,
    val subtitle: String? = null,
    override val thumbnail: String? = null,
) : MusicItem {
    val playlistId: String get() = browseId.removePrefix("VL")
}

/** Poveznica "Prikaži sve" iz neke sekcije. */
@Serializable
data class MoreLink(val browseId: String, val params: String? = null)

data class Section(
    val title: String,
    val items: List<MusicItem>,
    val more: MoreLink? = null,
) {
    val tracks: List<Track> get() = items.filterIsInstance<Track>()
}

data class PageHeader(
    val title: String,
    val subtitle: String? = null,
    val description: String? = null,
    val thumbnail: String? = null,
    val artists: List<ArtistRef> = emptyList(),
)

data class BrowsePage(
    val header: PageHeader?,
    val sections: List<Section>,
) {
    val allTracks: List<Track> get() = sections.flatMap { it.tracks }
}

data class SearchResults(
    val songs: List<Track> = emptyList(),
    val videos: List<Track> = emptyList(),
    val artists: List<ArtistItem> = emptyList(),
    val albums: List<AlbumItem> = emptyList(),
    val playlists: List<PlaylistItem> = emptyList(),
) {
    val isEmpty: Boolean
        get() = songs.isEmpty() && videos.isEmpty() && artists.isEmpty() && albums.isEmpty() && playlists.isEmpty()
}

/** Kategorija iz "Moods & genres". */
data class GenreCategory(val title: String, val browseId: String, val params: String?)

// ----------------------------------------------------------------- radio

@Serializable
data class Station(
    val uuid: String,
    val name: String,
    val url: String,
    val favicon: String? = null,
    val country: String? = null,
    val countryCode: String? = null,
    val tags: String? = null,
    val bitrate: Int? = null,
    val codec: String? = null,
    val language: String? = null,
    val homepage: String? = null,
    val votes: Int? = null,
)

@Serializable
data class Country(val name: String, val code: String, val stationCount: Int)
