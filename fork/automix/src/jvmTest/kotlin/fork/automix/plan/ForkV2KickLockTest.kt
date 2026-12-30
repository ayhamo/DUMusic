/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Automix v2's kick lock: [ForkV2KickLock.kickLock] on two synthetic songs whose kicks sit a known
 * distance apart, and [ForkV2Automix.kickLocked], which moves the plan's mix-in by what an app
 * measured.
 */
class ForkV2KickLockTest {

    private val rate = 12_000.0

    @AfterTest
    fun tearDown() {
        ForkV2Automix.kickLock = null
    }

    private fun blend(): ForkV2Planner.Plan = ForkV2Planner.Plan().apply {
        style = "blend"
        beatSec = 0.5
        mixOutTrackTime = 100.0
        mixInTrackTime = 20.0
        durationSec = 16.0
    }

    /** A song second [from] to [to] with a 50 Hz kick (40 ms decay) on every beat of [beatSec] from [first]. */
    private fun kicks(from: Double, to: Double, first: Double, beatSec: Double, rate: Double = this.rate): ForkV2KickLock.Side {
        val n = ((to - from) * rate).toInt()
        val x = FloatArray(n)
        var k = Math.floor((from - first) / beatSec)
        while (true) {
            val at = first + k * beatSec
            if (at > to) break
            val a = ((at - from) * rate).toInt()
            for (i in 0 until (0.2 * rate).toInt()) {
                val j = a + i
                if (j < 0 || j >= n) continue
                val t = i / rate
                x[j] += (0.8 * sin(2 * PI * 50 * t) * exp(-t / 0.04)).toFloat()
            }
            k++
        }
        return side(x, from, rate)
    }

    /** Low-passed under 400 Hz twice and kept every few samples (about 3 kHz). */
    private fun side(x: FloatArray, from: Double, rate: Double): ForkV2KickLock.Side {
        val low = ForkV2KickLock.biquad(ForkV2KickLock.biquad(x, true, 400.0, rate), true, 400.0, rate)
        val step = (rate / 3000).toInt()
        return ForkV2KickLock.Side(FloatArray(x.size / step) { low[it * step] }, rate / step, from)
    }

    @Test
    fun `a next song whose kicks come 25 ms late is cued 25 ms later`() {
        val p = blend()
        val out = kicks(90.0, 130.0, 100.0, 0.5)
        val inn = kicks(10.0, 50.0, 20.025, 0.5)
        val r = assertNotNull(ForkV2KickLock.kickLock(p, out, inn))
        assertNull(r.none, r.toString())
        assertTrue(abs(r.shift - 0.025) < 0.003, r.toString())
        assertTrue(ForkV2KickLock.moves(r.score, r.gain), r.toString())
    }

    /** What moved at 0.5 and 0.2 still does; a weaker match has to gain more. */
    @Test
    fun `a weak match moves the song only for a clear gain`() {
        for ((match, gain) in listOf(0.5 to 0.2, 0.669 to 0.359, 0.771 to 0.25, 0.488 to 0.48, 0.35 to 0.35)) assertTrue(ForkV2KickLock.moves(match, gain), "$match, $gain")
        for ((match, gain) in listOf(0.918 to 0.1, 0.808 to 0.0, 0.475 to 0.039, 0.616 to 0.161, 0.45 to 0.2, 0.34 to 0.5)) assertFalse(ForkV2KickLock.moves(match, gain), "$match, $gain")
    }

    /** A step of the onsets is whole samples: 0.952 ms at 44.1 kHz's 3150 Hz. Counted as 1 ms the kicks drifted 5%. */
    @Test
    fun `songs of 44 and 48 kHz lock too`() {
        for (a in listOf(44_100.0, 48_000.0)) for (b in listOf(44_100.0, 48_000.0)) {
            val r = assertNotNull(ForkV2KickLock.kickLock(blend(), kicks(90.0, 130.0, 100.0, 0.5, a), kicks(10.0, 50.0, 20.03, 0.5, b)))
            assertNull(r.none, "$a into $b: $r")
            assertEquals(0.03, r.shift, 0.002, "$a into $b: $r")
        }
    }

    @Test
    fun `the kept onsets give the same shift`() {
        fun kept(seconds: Double, first: Double) = kicks(0.0, seconds, first, 0.5).let { ForkV2KickLock.keptOnsets(it.data, it.rate) }
        val r = assertNotNull(ForkV2KickLock.kickLock(blend(), kept(130.0, 0.0), kept(50.0, 0.025)))
        assertNull(r.none, r.toString())
        assertTrue(abs(r.shift - 0.025) < 0.003, r.toString())
    }

    /** Too far for the kicks alone: they reach an eighth of a beat. */
    @Test
    fun `the start the measured beats point to is taken where the kicks fit there`() {
        val out = kicks(90.0, 130.0, 100.0, 0.5)
        fun lock(late: Double, hint: Double) = assertNotNull(ForkV2KickLock.kickLock(blend().apply { beatShift = hint }, out, kicks(10.0, 50.0, 20.0 + late, 0.5)))
        for (late in listOf(0.15, -0.12, 0.2)) {
            assertNotNull(lock(late, 0.0).none, "$late")
            val r = lock(late, late + 0.01)
            assertNull(r.none, "$late: $r")
            assertEquals(late, r.shift, 0.004, r.toString())
            assertNotNull(lock(late, if (late > 0) late - 0.25 else late + 0.25).none, "$late: a wrong hint")
        }
        assertEquals(0.02, lock(0.02, 0.15).shift, 0.004, "near kicks keep their own fix")
        assertNotNull(ForkV2KickLock.kickLock(blend().apply { mixInTrackTime = 0.05; beatShift = -0.12 }, out, kicks(0.0, 40.0, -0.07 + 0.5, 0.5))!!.none, "before the song's start")
    }

    @Test
    fun `the beats measured inside a blend say how far the next song is off`() {
        fun side(from: Double) = ForkV2Analysis.BeatSide().also { s -> s.bpm = 120.0; s.beats = DoubleArray(80) { from + it * 0.5 } }
        fun shift(late: Double, change: ForkV2Planner.Plan.() -> Unit = {}) = ForkV2KickLock.beatShift(
            blend().apply(change), ForkV2Analysis().also { it.tailBeats = side(90.0) }, ForkV2Analysis().also { it.headBeats = side(10.0 + late) },
        )
        for (late in listOf(0.12, -0.1)) assertEquals(late, shift(late), 1e-3)
        for (near in listOf(0.0, 0.03, -0.05)) assertEquals(0.0, shift(near))
        assertEquals(0.0, shift(0.12) { shape = "dropin" }, "only a plain blend")
        assertEquals(0.0, shift(0.12) { durationSec = 3.0 }, "too few beats to be sure")
        // the planner puts it on its plan, and a copy keeps it
        val from = ForkV2PlannerTest.song("a", 120.0, 200.0, 0.9)
        val to = ForkV2PlannerTest.song("b", 120.0, 180.0, 0.9)
        from.tailBeats = side(160.5)
        to.headBeats = side(0.62)
        val p = ForkV2PlannerTest.plan(ForkV2Planner.Settings().apply { version = 3 }, from, to, 60.0)
        assertEquals("blend", p.style)
        assertEquals(0.12, p.copy().beatShift, 0.01)
    }

    private fun beats(from: Double, wobble: Double = 0.0) = ForkV2Analysis.BeatSide().also { s ->
        s.bpm = 120.0
        s.beats = DoubleArray(80) { from + it * 0.5 + (it % 4 - 1.5) * wobble }
    }

    private fun gap(late: Double, wobble: Double = 0.0, change: ForkV2Planner.Plan.() -> Unit = {}) = ForkV2KickLock.beatGap(
        blend().apply(change), ForkV2Analysis().also { it.tailBeats = beats(90.0) }, ForkV2Analysis().also { it.headBeats = beats(10.0 + late, wobble) },
    )

    @Test
    fun `beats steadily 40 to 120 ms apart are a gap`() {
        for (late in listOf(-0.041, 0.051, -0.08, 0.119, -0.119)) assertEquals(late, gap(late), 1e-4)
        for (late in listOf(0.0, -0.039, 0.049, 0.121, -0.121)) assertEquals(0.0, gap(late), "$late")
        assertEquals(0.0, gap(0.08, wobble = 0.02), "unsteady")
        assertEquals(0.08, gap(0.08, wobble = 0.005), 0.006)
        assertEquals(0.0, gap(0.08) { durationSec = 3.0 }, "under 8 beats")
        assertEquals(0.0, gap(0.08) { shape = "muffle" }, "only a plain blend")
        assertEquals(0.08, gap(0.08) { durationSec = 16.0 / 1.05; outRate = 1.05; rate = 1.05 }, 1e-3, "both songs at another speed")
        // a next song played 5% faster: its beats are 0.525 of its own seconds apart
        val faster = ForkV2Analysis.BeatSide().also { b -> b.beats = DoubleArray(80) { 20.08 + (it - 20) * 0.525 } }
        val p = blend().apply { rate = 1.05 }
        assertEquals(0.08, ForkV2KickLock.beatGap(p, ForkV2Analysis().also { it.tailBeats = beats(90.0) }, ForkV2Analysis().also { it.headBeats = faster }), 1e-3, "in the next song's seconds")
    }

    /** One song in half time: every beat of the slow one has a partner, half of the fast one's have none. */
    @Test
    fun `half time beats are paired from the slow song`() {
        fun slow(from: Double) = ForkV2Analysis.BeatSide().also { s -> s.beats = DoubleArray(40) { from + it } }
        val fastNext = ForkV2KickLock.beatGap(blend(), ForkV2Analysis().also { it.tailBeats = slow(90.0) }, ForkV2Analysis().also { it.headBeats = beats(10.07) })
        val slowNext = ForkV2KickLock.beatGap(blend(), ForkV2Analysis().also { it.tailBeats = beats(90.0) }, ForkV2Analysis().also { it.headBeats = slow(10.07) })
        assertEquals(0.07, fastNext, 1e-3)
        assertEquals(0.07, slowNext, 1e-3)
    }

    @Test
    fun `where the kicks say nothing the measured beats move the next song`() {
        val out = kicks(90.0, 130.0, 100.0, 0.5)
        val silent = ForkV2KickLock.Side(FloatArray(120_000), 3000.0, 10.0)
        fun lock(next: ForkV2KickLock.Side, change: ForkV2Planner.Plan.() -> Unit = {}) = assertNotNull(ForkV2KickLock.kickLock(blend().apply { beatGap = 0.08 }.apply(change), out, next))
        val r = lock(silent)
        assertTrue(r.none == null && r.byBeats, r.toString())
        assertEquals(0.08, r.shift)
        assertNotNull(lock(silent) { beatGap = 0.0 }.none)
        assertNotNull(lock(silent) { windowIn = true }.none, "placed in the editor")
        assertNotNull(lock(silent) { mixInTrackTime = 0.05; beatGap = -0.08 }.none, "before the song's start")
        assertNotNull(lock(kicks(10.0, 50.0, 20.0, 0.5)).none, "the kicks line up already")
        assertFalse(lock(kicks(10.0, 50.0, 20.03, 0.5)).byBeats, "the kicks have an answer")
    }

    @Test
    fun `kicks that already line up are left alone`() {
        val p = blend()
        val r = assertNotNull(ForkV2KickLock.kickLock(p, kicks(90.0, 130.0, 100.0, 0.5), kicks(10.0, 50.0, 20.0, 0.5)))
        assertNotNull(r.none, r.toString())
    }

    @Test
    fun `the plan's mix-in moves by the measured shift`() {
        val measured = ForkV2KickLock.Result().apply { shift = 0.021; score = 0.9; gain = 0.5 }
        var asked = 0
        ForkV2Automix.kickLock = { fromId, toId, _, _ ->
            asked++
            assertEquals(Pair("a", "b"), Pair(fromId, toId))
            measured
        }
        val p = blend()
        val q = ForkV2Automix.kickLocked(p, "a", "b", 60.0)
        assertEquals(20.021, q.mixInTrackTime, 1e-9)
        assertSame(measured, q.kick)
        assertEquals(20.0, p.mixInTrackTime, "the planner's plan is not changed in place")
        assertEquals(1, asked)
    }

    @Test
    fun `nothing moves without a measurement, a refusal, a placed mix-in or a cue before the song`() {
        val p = blend()
        assertSame(p, ForkV2Automix.kickLocked(p, "a", "b", 60.0), "no app measures it")
        ForkV2Automix.kickLock = { _, _, _, _ -> null }
        assertSame(p, ForkV2Automix.kickLocked(p, "a", "b", 60.0), "not measured yet")
        ForkV2Automix.kickLock = { _, _, _, _ -> ForkV2KickLock.Result().apply { none = "no clear kick" } }
        assertSame(p, ForkV2Automix.kickLocked(p, "a", "b", 60.0), "a refusal")
        ForkV2Automix.kickLock = { _, _, _, _ -> ForkV2KickLock.Result().apply { shift = -0.03 } }
        val placed = blend().apply { windowIn = true }
        assertSame(placed, ForkV2Automix.kickLocked(placed, "a", "b", 60.0), "a mix-in placed in the editor")
        val atStart = blend().apply { mixInTrackTime = 0.01 }
        assertSame(atStart, ForkV2Automix.kickLocked(atStart, "a", "b", 60.0), "a cue before the song's start")
        val fade = blend().apply { style = "crossfade" }
        assertSame(fade, ForkV2Automix.kickLocked(fade, "a", "b", 60.0), "not a blend")
    }
}
