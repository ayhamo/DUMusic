/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.model

import kotlinx.serialization.Serializable
import org.simpmusic.fork.subsonic.json.RowsSerializer

/** The `subsonic-response` object. Each call fills one of the nullable fields, or none. */
@Serializable
internal data class SubsonicResponse(
    val status: String? = null,
    val version: String? = null,
    val type: String? = null,
    val serverVersion: String? = null,
    val openSubsonic: Boolean = false,
    val error: ServerError? = null,
    val artists: ArtistIndexes? = null,
    val artist: ArtistWithAlbums? = null,
    val album: AlbumWithSongs? = null,
    val song: Song? = null,
    val genres: GenreRows? = null,
    val albumList2: AlbumRows? = null,
    val randomSongs: SongRows? = null,
    val songsByGenre: SongRows? = null,
    val similarSongs2: SongRows? = null,
    val topSongs: SongRows? = null,
    val searchResult3: SearchResult? = null,
    val starred2: SearchResult? = null,
    val artistInfo2: ArtistInfo? = null,
    val playlists: PlaylistRows? = null,
    val playlist: PlaylistWithSongs? = null,
    val internetRadioStations: RadioRows? = null,
    val lyricsList: LyricsRows? = null,
    val bookmarks: BookmarkRows? = null,
    val playQueue: PlayQueue? = null,
    val tokenInfo: TokenInfo? = null,
    @Serializable(RowsSerializer::class) val openSubsonicExtensions: List<Extension> = emptyList(),
)

@Serializable
internal data class ServerError(val code: Int = 0, val message: String? = null)

@Serializable
internal data class TokenInfo(val username: String? = null)

// The one-field wrappers Subsonic puts around its lists.

@Serializable
internal data class ArtistIndexes(@Serializable(RowsSerializer::class) val index: List<ArtistIndex> = emptyList())

@Serializable
internal data class ArtistIndex(@Serializable(RowsSerializer::class) val artist: List<Artist> = emptyList())

@Serializable
internal data class AlbumRows(@Serializable(RowsSerializer::class) val album: List<Album> = emptyList())

@Serializable
internal data class SongRows(@Serializable(RowsSerializer::class) val song: List<Song> = emptyList())

@Serializable
internal data class GenreRows(@Serializable(RowsSerializer::class) val genre: List<Genre> = emptyList())

@Serializable
internal data class PlaylistRows(@Serializable(RowsSerializer::class) val playlist: List<Playlist> = emptyList())

@Serializable
internal data class RadioRows(
    @Serializable(RowsSerializer::class) val internetRadioStation: List<RadioStation> = emptyList(),
)

@Serializable
internal data class BookmarkRows(@Serializable(RowsSerializer::class) val bookmark: List<Bookmark> = emptyList())
