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
package com.simpmusic.media_jvm.fork.automix

import java.util.Collections
import kotlin.math.abs
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InStepTest {
    private val begun = System.nanoTime()

    /** Seconds since the test began. */
    private val now get() = (System.nanoTime() - begun) / 1e9

    private class Made(val at: () -> Double) : Deck {
        val speeds: MutableList<Double> = Collections.synchronizedList(ArrayList())
        val seeks: MutableList<Double> = Collections.synchronizedList(ArrayList())
        override val position get() = at()

        override fun speed(x: Double) {
            speeds += x
        }

        override fun seek(second: Double) {
            seeks += second
        }

        override fun gain(x: Double) = Unit
    }

    @Test
    fun cancelledInTheMiddleOfACorrectionTheSpeedIsRightAgain() =
        runBlocking {
            val late = Made { 10 + now - 0.4 }
            val job = launch { InStep.bring(late, { 10 + now }, { 60.0 }) {} }
            withTimeout(20_000) { while (late.speeds.isEmpty()) delay(10) }
            assertTrue("${late.speeds}", late.speeds.single() > 1)
            job.cancelAndJoin()
            assertEquals(1.0, late.speeds.last(), 0.0)
        }

    /** As mpv does at a song speed: every correction lands [landsSec] beside where it should. */
    private inner class Stretched(var off: Double, val landsSec: () -> Double) : Deck {
        private var x = 1.0
        private var since = 0.0
        var corrections = 0
        override val position get() = 10 + now + off

        override fun speed(x: Double) {
            if (this.x != 1.0) {
                off += (this.x - 1) * (now - since) + landsSec()
                corrections++
            }
            this.x = x
            since = now
        }

        override fun seek(second: Double) = Unit

        override fun gain(x: Double) = Unit
    }

    @Test
    fun whereAStretchedPlayerLandsAfterACorrectionIsLearned() =
        runBlocking {
            val deck = Stretched(-0.0143) { 0.0115 }
            val off = InStep.bring(deck, { 10 + now }, { 60.0 }, stretched = true) {}
            assertEquals(0.0, off!!, 0.006)
            assertTrue("${deck.corrections}", deck.corrections <= 3)
        }

    @Test
    fun aStretchedPlayerThatNeverSettlesIsTakenWhenNear() =
        runBlocking {
            var n = 0
            val deck = Stretched(0.030) { listOf(0.009, -0.008, 0.008)[n++ % 3] }
            val end = now + 11
            val off = InStep.bring(deck, { 10 + now }, { end - now }, stretched = true) {}
            assertTrue("$off", abs(off!!) < InStep.NEAR_SEC)
            // the same at x1 is no hand-over
            n = 0
            val until = now + 5
            assertNull(InStep.bring(Stretched(0.030) { 0.012 }, { 10 + now }, { until - now }) {})
        }

    @Test
    fun aLeaderThatEndsDuringTheReadingsMovesNobody() =
        runBlocking {
            var asked = 0
            // there for the first few readings, then nowhere
            val leader = Made { if (asked++ < 8) 100 + now else 0.0 }
            val follower = Made { 100 + now }
            val left = { leader.position.let { if (it < 90) 0.0 else 30.0 } }
            assertNull(InStep.bring(follower, { leader.position + 5 }, left) {})
            assertTrue("${follower.seeks} ${follower.speeds}", follower.seeks.isEmpty() && follower.speeds.isEmpty())
        }

    @Test
    fun noCorrectionIsBegunThatWouldOutlastTheLeader() =
        runBlocking {
            val late = Made { 10 + now - 0.4 }
            assertNull(InStep.bring(late, { 10 + now }, { 1.2 }) {})
            assertTrue("${late.speeds}", late.speeds.isEmpty())
        }

    @Test
    fun waitingEndsWhenTheDeckStopsButNotWhileItIsPaused() =
        runBlocking {
            val start = now
            assertTrue(InStep.reach(Made { 1 + now - start }, 1.3) { false })
            assertFalse(withTimeout(20_000) { InStep.reach(Made { 5.0 }, 9.0) { false } })
            // paused for longer than a stopped deck is given
            val from = now
            assertTrue(withTimeout(20_000) { InStep.reach(Made { if (now - from < 4) 5.0 else 9.0 }, 9.0) { true } })
        }
}
