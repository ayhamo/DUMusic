/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.bridge.fork

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.simpmusic.fork.spotifyapp.Found
import org.simpmusic.fork.spotifyapp.OpenedListState
import org.simpmusic.fork.spotifyapp.SpotifyRow

class SpotifyTest {
    private fun row(title: String, found: Found) = SpotifyRow(title, "Artist", null, found, null, title)

    @Test
    fun onlyRowsThatChangedAreSentAgain() =
        runBlocking {
            val first = listOf(row("a", Found.Looking), row("b", Found.Looking))
            val then = listOf(first[0], row("b", Found.Missing), row("c", Found.Looking))
            val lines = flowOf(OpenedListState(first), OpenedListState(then), OpenedListState(then, working = false)).changes().toList()
            assertEquals(listOf(listOf(0, 1), listOf(1, 2), emptyList()), lines.map { line -> line.rows.map { it.at } })
            assertEquals(listOf(2, 3, 3), lines.map { it.count })
        }
}
