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
package org.simpmusic.fork.subsonic.plays

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.simpmusic.fork.subsonic.error.SubsonicException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class PlayReportQueueTest {
    private class MemoryStore : PlayReportStore {
        var plays = emptyList<PlayReport>()
        override suspend fun load() = plays
        override suspend fun save(plays: List<PlayReport>) { this.plays = plays }
    }

    private class FakeServer(override val account: String = "ayla@http://nas") : PlayReportTarget {
        val counted = mutableListOf<String>()
        var failure: SubsonicException? = null
        var losesReply = false
        val refused = mutableSetOf<String>()

        override suspend fun report(play: PlayReport) {
            yield()
            failure?.let { throw it }
            if (play.songId in refused) throw SubsonicException.Refused(0, "no")
            counted += play.songId
            if (losesReply) throw SubsonicException.Timeout()
        }

        override suspend fun hasCounted(play: PlayReport): Boolean {
            failure?.let { throw it }
            return play.songId in counted
        }
    }

    private val store = MemoryStore()
    private val server = FakeServer()
    private val queue = PlayReportQueue(store, server)

    @Test
    fun `offline plays wait and go out later in order`() = runBlocking {
        server.failure = SubsonicException.NothingAnswered("nas")
        queue.add("a", 1)
        queue.add("b", 2)
        val stopped = queue.flush()
        assertEquals(0, stopped.sent)
        assertIs<SubsonicException.NothingAnswered>(stopped.stoppedBy)
        queue.add("c", 3)

        server.failure = null
        val afterRestart = PlayReportQueue(store, server)
        assertEquals(3, afterRestart.waiting())
        assertEquals(FlushResult(3, null), afterRestart.flush())
        assertEquals(listOf("a", "b", "c"), server.counted)
        assertEquals(0, afterRestart.waiting())
    }

    @Test
    fun `a play added twice counts once, also after it was sent`() = runBlocking {
        queue.add("a", 1)
        queue.add("a", 1)
        queue.flush()
        queue.add("a", 1)
        queue.flush()
        assertEquals(listOf("a"), server.counted)
        queue.add("a", 900) // heard again
        queue.flush()
        assertEquals(listOf("a", "a"), server.counted)
    }

    @Test
    fun `a play that arrived but whose answer was lost isn't sent again`() = runBlocking {
        server.losesReply = true
        queue.add("a", 1)
        assertIs<SubsonicException.Timeout>(queue.flush().stoppedBy)
        server.losesReply = false
        assertNull(PlayReportQueue(store, server).flush().stoppedBy)
        assertEquals(listOf("a"), server.counted)
    }

    @Test
    fun `two flushes at once don't send anything twice`() = runBlocking {
        repeat(5) { queue.add("s$it", it.toLong()) }
        List(3) { async { queue.flush() } }.awaitAll()
        assertEquals(List(5) { "s$it" }, server.counted)
    }

    @Test
    fun `a play the server never takes is dropped in the end and lets the others through`() = runBlocking {
        server.refused += "bad"
        queue.add("bad", 1)
        queue.add("good", 2)
        repeat(4) { assertIs<SubsonicException.Refused>(queue.flush().stoppedBy) }
        assertNull(queue.flush().stoppedBy)
        assertEquals(listOf("good"), server.counted)
    }

    @Test
    fun `a deleted song is dropped at once`() = runBlocking {
        queue.add("gone", 1)
        server.failure = SubsonicException.NotFound("Song not found")
        assertEquals(FlushResult(0, null), queue.flush())
        assertEquals(0, queue.waiting())
    }

    @Test
    fun `another account's plays wait for that account`() = runBlocking {
        val other = FakeServer("bo@http://nas")
        queue.add("a", 1)
        PlayReportQueue(store, other).flush()
        assertEquals(emptyList(), other.counted)
        assertEquals(1, queue.waiting())
    }
}
