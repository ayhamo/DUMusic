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
