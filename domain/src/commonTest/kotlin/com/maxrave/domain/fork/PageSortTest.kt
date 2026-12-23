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
