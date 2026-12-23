/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ListingTest {
    @Test
    fun `pages lead through a whole list and end`() {
        val all = (1..7).toList()
        val seen = mutableListOf<Int>()
        var page: Page? = Page(limit = 3)
        while (page != null) Listing.cut(all, page).let { seen += it.items; page = it.next }
        assertEquals(all, seen)
    }

    @Test
    fun `a full page without a total may go on`() {
        assertEquals(Page(2, 2), Listing.of(listOf(1, 2), Page(limit = 2)).next)
        assertNull(Listing.of(listOf(1), Page(limit = 2)).next)
        assertNull(Listing.of(listOf(1, 2), Page(limit = 2), total = 2).next)
        assertNull(Listing.of(emptyList<Int>(), Page(limit = 2), total = 9).next)
    }
}
