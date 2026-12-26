/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

import kotlin.test.Test
import kotlin.test.assertEquals

class ArtistTitlesTest {
    @Test
    fun songsAndAlbumsAreRead() {
        val answer =
            """
            {"resultCount":2,"results":[
            {"wrapperType":"artist","artistName":"Nirvana","artistId":112018},
            {"wrapperType":"track","kind":"song","trackName":"Lithium","collectionName":"Nevermind","trackTimeMillis":257053}]}
            """.trimIndent()
        assertEquals(setOf("Lithium", "Nevermind"), readArtistTitles(answer))
        assertEquals(emptySet(), readArtistTitles("""{"resultCount":0,"results":[]}"""))
    }
}
