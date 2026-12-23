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
import org.simpmusic.fork.subsonic.model.SearchResult
import org.simpmusic.fork.subsonic.model.Song

class SearchApi internal constructor(private val transport: Transport) {
    /** Each kind has its own page, so more songs can be asked for without the artists again ([Page.NONE]). */
    suspend fun search(
        query: String,
        artists: Page = Page(20),
        albums: Page = Page(20),
        songs: Page = Page(20),
    ): SearchResult = transport.call(
        "search3",
        params(
            "query" to query,
            "artistCount" to artists.count,
            "artistOffset" to artists.offset,
            "albumCount" to albums.count,
            "albumOffset" to albums.offset,
            "songCount" to songs.count,
            "songOffset" to songs.offset,
        ),
    ) { it.searchResult3 ?: SearchResult() }

    /** The whole library's songs, a page at a time: an OpenSubsonic server lists everything for an empty query. */
    suspend fun allSongs(page: Page): List<Song> = search("", Page.NONE, Page.NONE, page).songs
}
