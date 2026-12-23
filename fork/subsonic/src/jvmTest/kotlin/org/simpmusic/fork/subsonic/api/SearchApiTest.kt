/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.api

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.subsonic.SubsonicServerTest
import org.simpmusic.fork.subsonic.model.SearchResult
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchApiTest : SubsonicServerTest() {
    @Test
    fun search() {
        val found = asked(
            "search3",
            "query" to "daft & punk", "artistCount" to "5", "artistOffset" to "0",
            "albumCount" to "0", "albumOffset" to "0", "songCount" to "50", "songOffset" to "100",
            answer = "search",
        ) { search.search("daft & punk", artists = Page(5), albums = Page.NONE, songs = Page(50, offset = 100)) }
        assertEquals("Daft Punk", found.artists.single().name)
        assertEquals("Random Access Memories", found.albums.single().name)
        assertEquals(2, found.songs.size)
    }

    @Test
    fun `nothing found is an empty result`() {
        server.answer("search_empty")
        assertEquals(SearchResult(), runBlocking { client.search.search("zzz") })
    }

    @Test
    fun `the whole library is read page by page until a short one`() = runBlocking {
        server.answer("search")
        server.answer("search")
        server.answer("search_empty")
        val songs = pages(2) { client.search.allSongs(it) }.toList().flatten()
        assertEquals(4, songs.size)
        assertEquals(listOf("0", "2", "4"), server.requests.map { it.params["songOffset"] })
        assertEquals("", server.requests.first().params["query"])
    }
}
