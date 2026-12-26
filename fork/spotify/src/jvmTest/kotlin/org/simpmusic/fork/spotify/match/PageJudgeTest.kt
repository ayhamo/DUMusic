/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.match

import org.simpmusic.fork.spotify.model.YouTubeArtist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PageJudgeTest {
    private fun album(title: String, vararg results: String) =
        PageJudge.album(title, listOf("Weezer"), results.map { YouTubeAlbum(it, it, listOf("Weezer")) })?.title

    @Test
    fun `the exact album comes before another edition`() {
        assertEquals("Pinkerton", album("Pinkerton", "Pinkerton (Deluxe Edition)", "Pinkerton"))
        assertEquals("Pinkerton (Deluxe Edition)", album("Pinkerton", "Pinkerton (Deluxe Edition)"))
        assertEquals("Africa", album("Africa - Single", "Africa"))
    }

    @Test
    fun `another album or another artist is none`() {
        assertNull(album("Weezer (Blue Album)", "Weezer (Green Album)"))
        assertNull(album("Pinkerton", "Pinkerton (Live)", "Maladroit"))
        assertNull(PageJudge.album("Pinkerton", listOf("Weezer"), listOf(YouTubeAlbum("x", "Pinkerton", listOf("A Cover Band")))))
    }

    @Test
    fun `an artist by name alone only when there is one`() {
        val beatles = YouTubeArtist("The Beatles", "1")
        assertEquals(beatles, PageJudge.artist("Beatles", listOf(beatles, YouTubeArtist("Beatles Tribute", "2"))))
        assertNull(PageJudge.artist("Beatles", listOf(beatles, YouTubeArtist("Beatles", "3"))))
        assertNull(PageJudge.artist("Beatles", emptyList()))
    }
}
