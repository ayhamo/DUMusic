/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.http.Transport
import org.simpmusic.fork.subsonic.http.params
import org.simpmusic.fork.subsonic.model.ArtistInfo
import org.simpmusic.fork.subsonic.model.Song

/** What the server's sources (Last.fm and the like) add to the library. Empty when it has none. */
class DiscoveryApi internal constructor(private val transport: Transport) {
    /** Songs of this library that go with a song, album or artist. */
    suspend fun similarSongs(id: String, count: Int = 50): List<Song> =
        transport.call("getSimilarSongs2", params("id" to id, "count" to count)) { it.similarSongs2?.song.orEmpty() }

    /** Similar artists are only those in this library, unless [includeNotPresent]. */
    suspend fun artistInfo(artistId: String, count: Int = 20, includeNotPresent: Boolean = false): ArtistInfo =
        transport.call(
            "getArtistInfo2",
            params("id" to artistId, "count" to count, "includeNotPresent" to includeNotPresent),
        ) { it.artistInfo2 ?: ArtistInfo() }

    /** Subsonic asks by name; [artistId] makes it exact on servers with `topSongsByArtistId`, others ignore it. */
    suspend fun topSongs(artistName: String, artistId: String? = null, count: Int = 50): List<Song> =
        transport.call("getTopSongs", params("artist" to artistName, "id" to artistId, "count" to count)) {
            it.topSongs?.song.orEmpty()
        }
}
