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
