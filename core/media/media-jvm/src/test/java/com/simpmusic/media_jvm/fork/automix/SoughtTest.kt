/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What ends a mix that is heard: the user's seek or pause, or its own player failing. A song that stalls does not. */
class SoughtTest {
    private val begun = System.nanoTime()
    private val now get() = (System.nanoTime() - begun) / 1e9

    private class Made(val at: () -> Double) : Deck {
        val seeks = ArrayList<Double>()
        override val position get() = at()

        override fun speed(x: Double) = Unit

        override fun seek(second: Double) {
            seeks += second
        }

        override fun gain(x: Double) = Unit
    }

    private fun plays(mix: () -> Double, song: () -> Double, until: Double, stopped: () -> Boolean = { false }) =
        runBlocking { withTimeout(20_000) { InStep.playsTo(Made(mix), until, Made(song), stopped) } }

    @Test
    fun aSongThatStallsDoesNotEndTheMix() {
        // a second behind and more: the mix once broke off after 0.15 s of this
        assertTrue(plays({ now }, { 100.0 }, now + 1.5))
        // stalls, then goes on far behind; and one that is over, its player nowhere
        val from = now
        assertTrue(plays({ now }, { 100 + maxOf(0.0, now - from - 0.5) }, now + 1.5))
        assertTrue(plays({ now }, { 0.0 }, now + 1.5))
    }

    /** It was silent for good: nothing went on that would have told that the mix stands still. */
    @Test
    fun aMixThatFailsAfterItsFirstSongIsOverGoesOnToTheNext() {
        assertTrue(plays({ 0.0 }, { 0.0 }, 9.0))
        // the song ends while the mix already stands still
        val from = now
        assertTrue(plays({ 5.0 }, { if (now - from < 0.4) 100 + now else 0.0 }, 9.0))
    }

    @Test
    fun aSongThatFellBehindIsMovedToWhereItWasHeard() {
        fun moved(at: Double, heard: Double) = Made { at }.also { InStep.catchUp(it, heard, 200.0) }.seeks
        assertEquals(listOf(103.0), moved(100.0, 103.0))
        assertEquals(emptyList<Double>(), moved(100.0, 100.1))
        assertEquals(emptyList<Double>(), moved(100.0, 99.0))
        assertEquals(listOf(199.5), moved(198.0, 201.0)) // not to its end, where it would stop
        assertEquals(emptyList<Double>(), moved(0.0, 150.0)) // over: nothing moves it
    }

    @Test
    fun aSeekOrAPauseEndsItAtOnce() {
        val from = now
        assertFalse(plays({ now }, { 100 + now }, now + 10) { now > from + 0.3 })
        assertTrue("${now - from}", now - from < 2)
    }

    /** The next song opens quietly under the playing one and is heard already: gone after a pause, it would start twice. */
    @Test
    fun aPauseWhileBothAreHeardHoldsTheMix() {
        val from = now
        var heldAt = Double.NaN
        var held = 0.0
        val calls = ArrayList<Boolean>()
        fun pressed() = now - from in 0.3..0.8
        fun mix() = if (heldAt.isNaN()) now - held else heldAt
        fun on(both: Boolean, gone: () -> Boolean = { false }) = runBlocking {
            withTimeout(20_000) {
                InStep.playsOnTo(Made { mix() }, from + 1, Made { 100 + mix() }, ::pressed, gone, { both }) {
                    calls += it
                    if (it) heldAt = mix() else { held = now - heldAt; heldAt = Double.NaN }
                }
            }
        }
        assertTrue(on(true))
        assertEquals(listOf(true, false), calls)
        assertTrue("${now - from}", now - from > 1.4)
    }

    @Test
    fun aPauseInTheLastMomentHoldsItToo() {
        val from = now
        val calls = ArrayList<Boolean>()
        val there = runBlocking {
            withTimeout(20_000) {
                InStep.playsOnTo(Made { now }, from + 0.5, Made { 100 + now }, { now - from in 0.5..1.0 }, { false }, { true }) { calls += it }
            }
        }
        assertTrue(there)
        assertEquals(listOf(true, false), calls)
        assertTrue("${now - from}", now - from > 1.0)
    }

    @Test
    fun aPauseBeforeTheNextSongOrASeekInItGivesTheMixUp() {
        val from = now
        fun on(both: Boolean, gone: () -> Boolean) = runBlocking {
            withTimeout(20_000) { InStep.playsOnTo(Made { now }, from + 10, Made { 100 + now }, { now > from + 0.2 }, gone, { both }) {} }
        }
        assertFalse(on(false) { false })
        assertFalse(on(true) { now > from + 0.6 })
    }

    @Test
    fun aMixThatStallsForAMomentGoesOn() {
        val from = now
        assertTrue(plays({ if (now - from < 0.4) from else now }, { 100 + now }, from + 1))
        // the whole computer stood still
        val again = now
        assertTrue(plays({ if (now - again < 1.5) again else now }, { if (now - again < 1.5) 100.0 else 100 + now }, again + 2))
    }

    @Test
    fun aMixThatFailedGivesTheSongItsSoundBack() = assertFalse(plays({ 5.0 }, { 100 + now }, 9.0))
}
