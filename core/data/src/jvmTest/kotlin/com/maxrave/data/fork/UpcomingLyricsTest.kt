/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.data.entities.LyricsEntity
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.metadata.Line
import com.maxrave.domain.data.model.metadata.Lyrics
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class UpcomingLyricsTest {
    private val found = Lyrics(lines = listOf(Line("0", "1000", null, "found")), syncType = "LINE_SYNCED")
    private val stored = mutableMapOf<String, LyricsEntity>()
    private val asked = mutableListOf<SongEntity>()

    private fun run(
        find: suspend (SongEntity) -> Lyrics?,
        again: Duration = 5.minutes,
        length: Int? = 200,
        test: suspend (UpcomingLyrics) -> Unit,
    ) = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default)
        val lyrics =
            UpcomingLyrics(
                saved = { stored[it] },
                song = { null },
                length = { length },
                find = {
                    asked += it
                    find(it)
                },
                save = { stored[it.videoId] = it },
                scope = scope,
                again = again,
            )
        withTimeout(10.seconds) { test(lyrics) }
        scope.cancel()
    }

    @Test
    fun theyAreSavedOnceFetchReturnsAndLookedForOnce() =
        run({ found }) {
            it.fetch("a", "Title", "First, Second")
            it.fetch("a", "Title", "First, Second")
            assertEquals("found", stored["a"]?.lines?.single()?.words)
            assertEquals(listOf("Title" to listOf("First")), asked.map { song -> song.title to song.artistName })
        }

    @Test
    fun aSongIsLookedForByItsLengthOrNotAtAll() {
        run({ found }, length = null) { it.fetch("a", "", "") }
        assertEquals(0, asked.size + stored.size)
        run({ found }) { it.fetch("a", "", "") }
        assertEquals(200, asked.single().durationSeconds)
    }

    @Test
    fun savedOnesStay() {
        stored["a"] = LyricsEntity("a", false, emptyList(), "LINE_SYNCED")
        run({ found }) {
            it.fetch("a", "", "")
            assertEquals(0, asked.size)
        }
    }

    @Test
    fun aFailureIsNoLyrics() =
        run({ error("offline") }) {
            it.fetch("a", "", "")
            assertNull(stored["a"])
        }

    @Test
    fun aSongWithoutLyricsIsLookedForAgainLater() {
        run({ null }) { repeat(2) { _ -> it.fetch("a", "", "") } }
        assertEquals(1, asked.size)
        run({ if (asked.size < 3) null else found }, again = Duration.ZERO) { repeat(4) { _ -> it.fetch("a", "", "") } }
        assertEquals(3, asked.size, "until they are found")
    }

    @Test
    fun whoStopsWaitingStopsNobodyElse() {
        val answer = CompletableDeferred<Lyrics>()
        run({ answer.await() }) {
            withTimeoutOrNull(50.milliseconds) { it.fetch("a", "", "") }
            answer.complete(found)
            it.fetch("a", "", "")
            delay(1)
            assertEquals(1, stored.size)
        }
    }
}
