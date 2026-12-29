/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryPageTest {
    private val song = UnmatchedSong("zeta", "Zeta", "Artist", 2, null)

    /** Its songs never come. */
    private object Slow : SpotifyHistory {
        override val state = MutableStateFlow(HistoryState(songsToFind = 3))

        override suspend fun refresh() = Unit

        override fun import(uris: List<String>) = Unit

        override fun undo(importId: Long) = Unit

        override suspend fun unmatched(): List<UnmatchedSong> = awaitCancellation()
    }

    @Test
    fun `the page opened again begins with the songs it had`() = runBlocking {
        assertEquals(HistoryPage(HistoryState(songsToFind = 3), listOf(song)), Slow.page(emptyFlow(), listOf(song)).first())
        assertEquals(emptyList(), Slow.page(emptyFlow()).first().unmatched)
    }
}
