/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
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
