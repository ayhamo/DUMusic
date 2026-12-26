/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.data.model.browse.album.Track
import kotlin.test.Test
import kotlin.test.assertEquals

class PageSortTest {
    private val page = listOf("Bravo", "alpha", "Charlie", "Alpha").map(::song)

    @Test
    fun `each order`() {
        assertEquals(listOf("Bravo", "alpha", "Charlie", "Alpha"), sorted(PageSort.ORIGINAL))
        assertEquals(listOf("Alpha", "Charlie", "alpha", "Bravo"), sorted(PageSort.REVERSED))
        assertEquals(listOf("alpha", "Alpha", "Bravo", "Charlie"), sorted(PageSort.TITLE))
        assertEquals(listOf("Charlie", "Bravo", "alpha", "Alpha"), sorted(PageSort.TITLE_REVERSED))
    }

    @Test
    fun `the places songs come from`() {
        assertEquals(listOf(1, 3, 0, 2), PageSort.TITLE.order(page.map { it.title }))
        assertEquals(listOf(0, 1, 2, 3), PageSort.ORIGINAL.order(page.map { it.title }))
    }

    private fun sorted(sort: PageSort) = sort.of(page).map { it.title }

    private fun song(title: String) =
        Track(
            album = null,
            artists = null,
            duration = null,
            durationSeconds = null,
            isAvailable = true,
            isExplicit = false,
            likeStatus = null,
            thumbnails = null,
            title = title,
            videoId = title,
            videoType = null,
            category = null,
            feedbackTokens = null,
            resultType = null,
        )
}
