/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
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
    fun aMixThatStandsStillIsNotAtItsEnd() {
        var at = 40.0
        val time = TimeLeft(settled = 30.0, end = 55.0, pace = 1.0) { at }
        assertEquals(14.0, time.left(), 1e-9)
        at = 0.0 // no sound reaches the device
        assertEquals(0.0, time.left(), 0.0)
        assertFalse(time.atEnd)
        at = 54.5
        assertTrue(time.left() <= 0)
        assertTrue(time.atEnd)
        at = 0.0 // the file is over
        time.left()
        assertTrue(time.atEnd)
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
    fun aMillisecondOffIsCorrectedWhileThereIsTime() =
        runBlocking {
            val deck = Stretched(0.0009) { 0.0 }
            val off = InStep.bring(deck, { 10 + now }, { 60.0 }) {}
            assertTrue("$off", abs(off!!) < 0.0004)
            assertTrue("${deck.corrections}", deck.corrections in 1..3)
            // no time for a correction: it will do
            val end = now + 2.0
            val late = Stretched(0.0009) { 0.0 }
            assertEquals(0.0009, InStep.bring(late, { 10 + now }, { end - now }) {}!!, 0.0003)
            assertEquals(0, late.corrections)
        }

    /** 0.9 ms off is good enough for a mix when the time runs out. It was corrected without the time to look again, and lost. */
    @Test
    fun whatIsNearEnoughIsNotLostForWantOfTime() =
        runBlocking {
            // a round would just fit on paper: taken as it is
            val short = Stretched(0.0009) { 0.0 }
            assertEquals(0.0009, InStep.bring(short, { 10 + now }, { if (short.corrections == 0) 2.2 else 0.9 }) {}!!, 0.0003)
            assertEquals(0, short.corrections)
            // corrected, and then the time went faster than planned
            val late = Stretched(0.0009) { 0.0 }
            assertEquals(0.0009, InStep.bring(late, { 10 + now }, { if (late.corrections == 0) 3.0 else 0.9 }) {}!!, 0.0003)
            assertEquals(1, late.corrections)
            // but not when the leader is gone, and not when it was too far off
            val gone = Stretched(0.0009) { 0.0 }
            assertNull(InStep.bring(gone, { 10 + now }, { if (gone.corrections == 0) 3.0 else 0.0 }) {})
            val far = Stretched(0.02) { 0.0 }
            assertNull(InStep.bring(far, { 10 + now }, { if (far.corrections == 0) 3.0 else 0.9 }) {})
        }

    @Test
    fun twoCopiesThatAreNotExactlyInStepAreHeardTogetherOnlyBriefly() =
        runBlocking {
            class Heard : Deck {
                val gains = ArrayList<Double>()
                override val position = 1.0

                override fun speed(x: Double) = Unit

                override fun seek(second: Double) = Unit

                override fun gain(x: Double) {
                    gains += x
                }
            }

            suspend fun steps(off: Double?): Int {
                val from = Heard()
                val to = Heard()
                InStep.pass(from, to, off)
                for (i in to.gains.indices) assertEquals(1.0, from.gains[i] + to.gains[i], 1e-9)
                assertEquals(1.0, to.gains.last(), 0.0)
                return to.gains.size
            }
            assertEquals(10, steps(0.00005))
            assertEquals(5, steps(0.0009))
            assertEquals(5, steps(null))
        }

    /** A player's volume is heard [LATE_SEC] after it is set, and a player that is let go of is silent at once. */
    private inner class Buffered(first: Double) : Deck {
        private val set = Collections.synchronizedList(mutableListOf(-1.0 to first))
        override val position get() = 10 + now

        override fun speed(x: Double) = Unit

        override fun seek(second: Double) = Unit

        override fun gain(x: Double) {
            set += now to x
        }

        fun heardAt(second: Double) = synchronized(set) { set.last { it.first <= second - LATE_SEC }.second }
    }

    @Test
    fun thePlayerPassedFromIsNeededNoMoreOnceItIsLetGoOf() =
        runBlocking {
            for (off in listOf(0.0, 0.0009, null)) {
                val from = Buffered(1.0)
                val to = Buffered(0.0)
                InStep.passOn(from, to, off)
                val letGo = now
                assertEquals("still heard, and cut off", 0.0, from.heardAt(letGo), 0.0)
                assertEquals("not up yet", 1.0, to.heardAt(letGo), 0.0)
            }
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
    fun aSongThatStillLoadsIsWaitedForAndNotSoughtAgainAndAgain() =
        runBlocking {
            val deck = Slow(readyAt = now + 2, at = 10.0)
            val end = now + 25
            val off = withTimeout(22_000) { InStep.bring(deck, { 30 + now }, { end - now }) {} }
            // one to where the mix is, and one more for the second that took to load
            assertTrue("${deck.seeks}", deck.seeks in 1..2)
            assertTrue("$off", off != null && abs(off) < InStep.CLOSE_SEC)
        }

    /** Stands still until [readyAt], then plays on from [at]. The first seek loads for a second, later ones find the place loaded. */
    private inner class Slow(var readyAt: Double, var at: Double) : Deck {
        private var x = 1.0
        var seeks = 0
        override val position get() = at + maxOf(0.0, now - readyAt) * x

        override fun speed(x: Double) {
            at = position
            readyAt = maxOf(readyAt, now)
            this.x = x
        }

        override fun seek(second: Double) {
            at = second
            readyAt = now + if (seeks++ == 0) 1.0 else 0.05
        }

        override fun gain(x: Double) = Unit
    }

    @Test
    fun aSongThatNeverLoadsIsGivenUpWhenTheMixEnds() =
        runBlocking {
            val until = now + 1.5
            val deck = Made { 0.0 }
            assertFalse(InStep.starts(deck) { until - now })
            assertNull(InStep.bring(deck, { 30 + now }, { until + 1 - now }) {})
            assertTrue("${deck.seeks}", deck.seeks.isEmpty())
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

    private companion object {
        /** What the sound system held back in the recordings, and some more. */
        const val LATE_SEC = 0.25
    }
}
