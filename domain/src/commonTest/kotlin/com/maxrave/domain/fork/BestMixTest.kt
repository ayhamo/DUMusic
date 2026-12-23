package com.maxrave.domain.fork

import kotlin.test.Test
import kotlin.test.assertEquals

class BestMixTest {
    private fun <T> List<T>.moved(order: List<Int>) = toMutableList().also { l -> BestMix.moves(order).forEach { (from, to) -> l.add(to, l.removeAt(from)) } }

    @Test
    fun movesGiveTheOrder() {
        val songs = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("c", "a", "e", "b", "d"), songs.moved(listOf(2, 0, 4, 1, 3)))
        assertEquals(emptyList(), BestMix.moves(listOf(0, 1, 2)))
    }

    @Test
    fun restoreKeepsPlayedSongsOutAndNewOnesLast() {
        val old = listOf("a", "b", "c", "a", "d")
        val now = listOf("d", "new", "a", "c", "a") // b has played
        assertEquals(listOf("a", "c", "a", "d", "new"), now.moved(BestMix.oldOrder(now, old)))
    }
}
