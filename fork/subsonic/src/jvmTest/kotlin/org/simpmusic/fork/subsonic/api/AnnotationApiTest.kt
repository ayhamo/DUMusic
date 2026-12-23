/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.SubsonicServerTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AnnotationApiTest : SubsonicServerTest() {
    @Test
    fun starred() {
        val starred = asked("getStarred2", answer = "starred") { annotations.starred() }
        assertEquals("s1", starred.songs.single().id)
        assertEquals("ar1", starred.artists.single().id)
        assertTrue(starred.albums.isEmpty())
    }

    @Test
    fun star() {
        asked("star", "id" to "s1") { annotations.star(StarItem.Song("s1")) }
        asked("star", "albumId" to "al1") { annotations.star(StarItem.Album("al1")) }
        asked("star", "artistId" to "ar1") { annotations.star(StarItem.Artist("ar1")) }
    }

    @Test
    fun unstar() = asked("unstar", "id" to "s1") { annotations.unstar(StarItem.Song("s1")) }

    @Test
    fun rate() {
        asked("setRating", "id" to "s1", "rating" to "4") { annotations.rate("s1", 4) }
        assertFailsWith<IllegalArgumentException> { asked("setRating") { annotations.rate("s1", 6) } }
    }

    @Test
    fun nowPlaying() = asked("scrobble", "id" to "s1", "submission" to "false") { annotations.nowPlaying("s1") }

    @Test
    fun played() = asked("scrobble", "id" to "s1", "time" to "1766480000000", "submission" to "true") {
        annotations.played("s1", 1_766_480_000_000)
    }
}
