/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
