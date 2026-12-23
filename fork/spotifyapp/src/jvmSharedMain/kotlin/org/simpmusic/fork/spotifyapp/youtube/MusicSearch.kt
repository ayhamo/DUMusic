/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.youtube

import com.maxrave.kotlinytmusicscraper.YouTube
import com.maxrave.kotlinytmusicscraper.models.SongItem
import org.simpmusic.fork.spotify.match.YouTubeSearch
import org.simpmusic.fork.spotify.model.YouTubeSong

/** YouTube Music's search, songs only. */
class MusicSearch(private val youtube: YouTube) : YouTubeSearch {
    override suspend fun songs(query: String): List<YouTubeSong> =
        youtube.search(query, YouTube.SearchFilter.FILTER_SONG).getOrThrow().items.filterIsInstance<SongItem>().map { it.toYouTubeSong() }
}
