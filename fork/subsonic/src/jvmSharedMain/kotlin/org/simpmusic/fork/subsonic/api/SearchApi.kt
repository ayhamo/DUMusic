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
