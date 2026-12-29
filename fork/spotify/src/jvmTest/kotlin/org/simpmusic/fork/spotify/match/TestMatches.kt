/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.match

import org.simpmusic.fork.spotify.model.YouTubeArtist
import org.simpmusic.fork.spotify.model.YouTubeSong

class TestMatchStore : MatchStore {
    val rows = LinkedHashMap<String, SongMatch>()

    /** How often matches were read by their keys. */
    var reads = 0

    override suspend fun get(keys: Collection<String>): List<SongMatch> {
        reads++
        return keys.mapNotNull { rows[it] }
    }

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
