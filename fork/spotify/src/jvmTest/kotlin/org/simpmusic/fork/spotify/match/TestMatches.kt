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
package org.simpmusic.fork.spotify.match

import org.simpmusic.fork.spotify.model.YouTubeArtist
import org.simpmusic.fork.spotify.model.YouTubeSong

class TestMatchStore : MatchStore {
    val rows = LinkedHashMap<String, SongMatch>()

    override suspend fun get(keys: Collection<String>) = keys.mapNotNull { rows[it] }

    override suspend fun put(matches: List<SongMatch>) = matches.forEach { rows[it.key] = it }

    override suspend fun withCertainty(certainty: Certainty) = rows.values.filter { it.certainty == certainty }
}

/** YouTube Music's catalogue: finds songs that share a word with the question. */
class TestSearch(vararg songs: YouTubeSong) : YouTubeSearch {
    val songs = songs.toMutableList()
    val asked = ArrayList<String>()
    var failure: Exception? = null

    override suspend fun songs(query: String): List<YouTubeSong> {
        asked += query
        failure?.let { throw it }
        val words = plainText(query).split(' ')
        return songs.filter { song -> plainText(song.title).split(' ').any { it in words } }
    }
}

fun youtubeSong(id: String, title: String, artist: String = "Artist", seconds: Int = 200, isVideo: Boolean = false, explicit: Boolean = false) =
    YouTubeSong(id, title, listOf(YouTubeArtist(artist, "channel-$artist")), seconds * 1000L, isVideo = isVideo, explicit = explicit)
