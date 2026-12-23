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
package org.simpmusic.fork.sources.library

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
}
