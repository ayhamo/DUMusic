/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class ForkRecoveryTest {
    private var now = 1_000_000L
    private val recovery = ForkRecovery { now }

    @Test
    fun keepsThePositionEvenWhenARetryFailsBeforeItSeeks() {
        assertEquals(61_000, recovery.onFailure("a", 61_000))
        assertEquals(61_000, recovery.onFailure("a", 0))
        assertEquals(62_000, recovery.onFailure("a", 62_000))
    }

    @Test
    fun givesUpAfterTheLastRetryAndStartsFreshOnTheNextPlay() {
        repeat(ForkRecovery.MAX_RETRIES) { assertEquals(5_000, recovery.onFailure("a", 5_000)) }
        assertNull(recovery.onFailure("a", 5_000))
        assertEquals(0, recovery.onFailure("a", 0))
    }

    @Test
    fun aFewSecondsOfPlayingDoNotEarnRetriesBack() {
        repeat(ForkRecovery.MAX_RETRIES) { recovery.onFailure("a", 5_000L + it * 3_000) }
        assertNull(recovery.onFailure("a", 20_000))
    }

    @Test
    fun thirtySecondsOfPlayingDo() {
        repeat(ForkRecovery.MAX_RETRIES) { recovery.onFailure("a", 5_000) }
        assertEquals(35_000, recovery.onFailure("a", 35_000))
    }

    @Test
    fun anotherSongOrALongPauseStartsFresh() {
        repeat(ForkRecovery.MAX_RETRIES) { recovery.onFailure("a", 5_000) }
        assertEquals(0, recovery.onFailure("b", 0))
        repeat(ForkRecovery.MAX_RETRIES - 1) { recovery.onFailure("b", 0) }
        now += 6 * 60_000
        assertEquals(1_000, recovery.onFailure("b", 1_000))
    }

    @Test
    fun aCutOffSongIsNotAnEnd() {
        assertTrue(recovery.endedEarly("a", 60_000, 200_000))
        assertFalse(recovery.endedEarly("a", 60_500, 200_000), "same place twice is the real end")
        assertTrue(recovery.endedEarly("a", 120_000, 200_000))
        assertFalse(recovery.endedEarly("a", 195_000, 200_000))
        assertFalse(recovery.endedEarly("a", 60_000, 0), "length unknown")
    }

    @Test
    fun skipsThreeSongsThenStops() {
        val limit = ForkSkipLimit()
        repeat(ForkSkipLimit.MAX_SKIPS) { assertTrue(limit.trySkip()) }
        assertFalse(limit.trySkip())
        assertTrue(limit.trySkip(), "the listener pressed play again")
    }

    @Test
    fun onlyRealPlayingClearsTheSkips() {
        val limit = ForkSkipLimit()
        repeat(ForkSkipLimit.MAX_SKIPS) { limit.trySkip() }
        limit.onProgress("d", 40_000)
        limit.onProgress("d", 45_000)
        assertFalse(limit.trySkip(), "resumed at 40 s, heard 5 s")
        repeat(ForkSkipLimit.MAX_SKIPS) { limit.trySkip() }
        limit.onProgress("e", 0)
        limit.onProgress("e", 30_000)
        assertTrue(limit.trySkip())
    }

    @Test
    fun aSongWaitsForTheConnectionWhileItIsWanted() = runBlocking {
        var asked = 0
        val wait = ConnectionWait(every = 1.milliseconds)
        assertTrue(wait.until({ true }) { ++asked == 3 }, "back at the third try")
        assertEquals(3, asked)
        var wanted = 3
        assertFalse(wait.until({ wanted-- > 0 }) { false }, "paused or skipped meanwhile")
        assertFalse(ConnectionWait(1.milliseconds, atMost = 20.milliseconds).until({ true }) { false }, "gone for too long")
    }

    @Test
    fun aDeviceThatSleptThroughTheWaitStaysSilent() = runBlocking {
        val start = now
        assertFalse(ConnectionWait(1.milliseconds, nowMs = { now }).until({ now += 11 * 60_000; true }) { true }, "slept before the question")
        now = start
        assertFalse(ConnectionWait(1.milliseconds, nowMs = { now }).until({ true }) { now += 11 * 60_000; true }, "slept during it")
    }

    @Test
    fun theButtonKnowsOfTheWaitAndOfItsEnd() = runBlocking {
        val told = ArrayList<Boolean>()
        val wait = ConnectionWait(1.milliseconds) { told += it }
        assertTrue(wait.until({ true }) { wait.active })
        val job = launch { wait.until({ true }) { false } }
        while (!wait.active) delay(1)
        job.cancelAndJoin()
        assertFalse(wait.active, "Pause cancels it")
        assertEquals(listOf(true, false, true, false), told)
    }
}
