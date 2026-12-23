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

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.subsonic.SubsonicServerTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AlbumListApiTest : SubsonicServerTest() {
    @Test
    fun albums() {
        val albums = asked("getAlbumList2", "type" to "newest", "size" to "20", "offset" to "40", answer = "album_list") {
            albumLists.albums(AlbumListType.Newest, Page(20, offset = 40))
        }
        assertEquals(listOf("al1", "al2"), albums.map { it.id })
    }

    @Test
    fun `every type is asked for by its Subsonic name`() = runBlocking {
        val types = mapOf(
            AlbumListType.Random to "random",
            AlbumListType.Newest to "newest",
            AlbumListType.Highest to "highest",
            AlbumListType.Frequent to "frequent",
            AlbumListType.Recent to "recent",
            AlbumListType.ByName to "alphabeticalByName",
            AlbumListType.ByArtist to "alphabeticalByArtist",
            AlbumListType.Starred to "starred",
            AlbumListType.ByYear(2020, 2010) to "byYear",
            AlbumListType.ByGenre("Rock") to "byGenre",
        )
        types.forEach { (type, name) ->
            server.answer("album_list")
            client.albumLists.albums(type)
            assertEquals(name, server.requests.last().params["type"])
        }
    }

    @Test
    fun `a year or genre list brings its filter`() {
        asked("getAlbumList2", "type" to "byYear", "size" to "50", "offset" to "0", "fromYear" to "2020", "toYear" to "2010") {
            albumLists.albums(AlbumListType.ByYear(2020, 2010))
        }
        asked("getAlbumList2", "type" to "byGenre", "size" to "50", "offset" to "0", "genre" to "Drum & Bass") {
            albumLists.albums(AlbumListType.ByGenre("Drum & Bass"))
        }
    }
}
