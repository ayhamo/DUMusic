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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BestMixTest {
    private fun <T> List<T>.moved(order: List<Int>) = toMutableList().also { l -> BestMix.moves(order).forEach { (from, to) -> l.add(to, l.removeAt(from)) } }

    @Test
    fun movesGiveTheOrder() {
        val songs = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("c", "a", "e", "b", "d"), songs.moved(listOf(2, 0, 4, 1, 3)))
        assertEquals(emptyList(), BestMix.moves(listOf(0, 1, 2)))
    }

    @Test
    fun restoreIsOfferedOnlyForTheSameQueueInAnotherOrder() {
        val old = listOf("a", "b", "c", "d")
        assertTrue(BestMix.isRestorable(listOf("d", "a", "c", "new"), old))
        assertFalse(BestMix.isRestorable(listOf("b", "c", "d", "new"), old)) // nothing to bring back
        assertFalse(BestMix.isRestorable(listOf("d", "x", "a", "y", "z"), old)) // another queue
        assertFalse(BestMix.isRestorable(emptyList(), old))
    }

    @Test
    fun restoreKeepsPlayedSongsOutAndNewOnesLast() {
        val old = listOf("a", "b", "c", "a", "d")
        val now = listOf("d", "new", "a", "c", "a") // b has played
        assertEquals(listOf("a", "c", "a", "d", "new"), now.moved(BestMix.oldOrder(now, old)))
    }
}
