/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.error.SubsonicException
import org.simpmusic.fork.subsonic.http.Transport
import org.simpmusic.fork.subsonic.http.params
import org.simpmusic.fork.subsonic.model.AlbumWithSongs
import org.simpmusic.fork.subsonic.model.Artist
import org.simpmusic.fork.subsonic.model.ArtistWithAlbums
import org.simpmusic.fork.subsonic.model.Genre
import org.simpmusic.fork.subsonic.model.Song

/** The library by artist, album, song and genre. */
class BrowsingApi internal constructor(private val transport: Transport) {
    /** Every artist of the library, in the server's order. */
    suspend fun artists(): List<Artist> =
        transport.call("getArtists") { answer -> answer.artists?.index.orEmpty().flatMap { it.artist } }

    suspend fun artist(id: String): ArtistWithAlbums =
        transport.call("getArtist", params("id" to id)) { it.artist ?: missing("artist") }

    suspend fun album(id: String): AlbumWithSongs =
        transport.call("getAlbum", params("id" to id)) { it.album ?: missing("album") }

    suspend fun song(id: String): Song =
        transport.call("getSong", params("id" to id)) { it.song ?: missing("song") }

    suspend fun genres(): List<Genre> = transport.call("getGenres") { it.genres?.genre.orEmpty() }

    suspend fun songsByGenre(genre: String, page: Page = Page(50)): List<Song> =
        transport.call("getSongsByGenre", params("genre" to genre, "count" to page.count, "offset" to page.offset)) {
            it.songsByGenre?.song.orEmpty()
        }

    suspend fun randomSongs(count: Int = 50): List<Song> =
        transport.call("getRandomSongs", params("size" to count)) { it.randomSongs?.song.orEmpty() }

    private fun missing(what: String): Nothing = throw SubsonicException.NotFound("The server doesn't have that $what")
}
