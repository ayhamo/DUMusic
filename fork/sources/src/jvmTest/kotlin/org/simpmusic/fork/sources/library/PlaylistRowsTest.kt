/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.library

import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.Listing
import kotlinx.coroutines.runBlocking
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PlaylistRowsTest {
    /** `a` is a song, `-` a film. */
    private fun rows(songs: String) = songs.mapIndexed { i, c -> PlaylistRow("$i", "$c".takeIf { c != '-' }) }

    private fun after(songs: String, moves: List<RowMove>): String {
        val now = rows(songs).toMutableList()
        moves.forEach { move ->
            val row = now.first { it.id == move.id }
            now.remove(row)
            now.add(move.index, row)
            assertEquals(move.after, now.getOrNull(move.index - 1)?.id)
        }
        return now.joinToString("") { it.song ?: "-" }
    }

    private fun wanted(songs: String) = songs.map { "$it" }

    @Test
    fun `one dragged song is one move`() {
        assertEquals(listOf(RowMove("0", 3, "3")), rows("abcde").movesTo(wanted("bcdae")))
        assertEquals(listOf(RowMove("4", 0, null)), rows("abcde").movesTo(wanted("eabcd")))
        assertEquals(emptyList(), rows("aba").movesTo(wanted("aba")))
    }

    @Test
    fun `any order is reached and films keep their place`() {
        val random = Random(7)
        repeat(300) {
            val songs = List(random.nextInt(1, 9)) { "aabcd-"[random.nextInt(6)] }.joinToString("")
            val new = songs.filter { it != '-' }.toList().shuffled(random)
            val rest = new.iterator()
            val expected = songs.map { if (it == '-') it else rest.next() }.joinToString("")
            assertEquals(expected, after(songs, rows(songs).movesTo(new.map { "$it" })), songs)
        }
    }

    @Test
    fun `positions count songs only`() {
        assertEquals(listOf("0", "3"), rows("a-ab").at(setOf(2, 0)))
        assertFailsWith<SourceException> { rows("a-ab").at(setOf(3)) }
        assertFailsWith<SourceException> { rows("ab").movesTo(wanted("abc")) }
    }

    @Test
    fun `a part of a list is refused`(): Unit = runBlocking {
        assertEquals(3, allRows { page -> Listing.of(rows("abc").drop(page.offset).take(2), page, 3) }.size)
        assertFailsWith<SourceException> { allRows { page -> Listing.of(rows("ab").drop(page.offset), page, 3) } }
    }

    @Test
    fun `copies of a song that share a place aren't touched`() {
        val rows = listOf(PlaylistRow("x", "a"), PlaylistRow("y", "b"), PlaylistRow("x", "a"))
        assertEquals(Problem.NotSupported, assertFailsWith<SourceException> { rows.at(setOf(0)) }.problem)
        assertEquals(Problem.NotSupported, assertFailsWith<SourceException> { rows.movesTo(wanted("baa")) }.problem)
        assertEquals(listOf("y"), rows.at(setOf(1)))
    }
}
