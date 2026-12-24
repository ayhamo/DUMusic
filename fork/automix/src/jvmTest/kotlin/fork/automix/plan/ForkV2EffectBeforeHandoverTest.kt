/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import fork.automix.plan.ForkV2PlannerTest.Companion.flat
import fork.automix.plan.ForkV2PlannerTest.Companion.song
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Automix v2 as the extension (versions.md "Tempo", "Beatmatch or do nothing", "Tempo too far
 * apart", "Loop mix"): the glide up to 12% (the loop mix 8%), music videos looping on their own downbeats, and an
 * effect before the hand-over. Morph's EffectBeforeHandoverTest, case for case.
 */
class ForkV2EffectBeforeHandoverTest {
    @BeforeTest
    fun noHistory() = ForkV2Moves.clear()

    @AfterTest
    fun forget() = ForkV2Moves.clear()

    private fun v2() = ForkV2Planner.Settings().also { it.version = 3 }

    private fun plan(a: ForkV2Analysis, b: ForkV2Analysis) = ForkV2PlannerTest.plan(v2(), a, b, 60.0)

    private fun echoHeard() = ForkV2Moves.heard(ForkV2Planner.Plan().also { it.style = "blend"; it.shape = "echo" })

    /** The vocal mask over [from, to) at 10 fps, sung (0.9) over [sungFrom, sungTo). */
    private fun mask(from: Double, to: Double, sungFrom: Double, sungTo: Double) = ForkV2Analysis.VocalWindow().also { w ->
        w.startSec = from
        w.fps = 10.0
        w.curve = FloatArray(Math.round((to - from) * 10).toInt()) { i -> val t = from + i / 10.0; if (t >= sungFrom && t < sungTo) 0.9f else 0f }
    }

    /** Model downbeats every bar (120 BPM: 2 s) over [from, to]. */
    private fun downbeats(from: Double, to: Double) = ForkV2Analysis.BeatSide().also { b ->
        b.bpm = 120.0
        b.downbeats = DoubleArray(Math.floor((to - from) / 2).toInt() + 1) { from + 2 * it }
    }

    @Test
    fun tenPercentApartGlides() {
        // 8% until 2026-12-01: then no beat match; now the glide, each song at x1.0 at its loud end
        val p = plan(song("a", 120.0, 200.0, 0.9), song("b", 132.0, 180.0, 0.9))
        assertEquals("blend", p.style, p.reason)
        assertNotNull(p.glide)
        assertEquals(1.0, p.outRate, 1e-9)
        // 13% apart: still no beat match
        val far = plan(song("a", 120.0, 200.0, 0.9), song("b", 136.0, 180.0, 0.9))
        assertFalse(far.style == "blend" && far.glide != null)
        assertTrue(far.reason!!.startsWith("tempos 13% apart (v2 stretches at most 12%)"), far.reason)
    }

    @Test
    fun slowerByElevenPercentGlidesToo() {
        // Classic's -10% no longer applies to v2: the glide slows a song only at its quiet end
        val p = plan(song("a", 133.0, 200.0, 0.9), song("b", 120.0, 180.0, 0.9))
        assertEquals("blend", p.style, p.reason)
        assertNotNull(p.glide)
    }

    @Test
    fun nextSongWithNoGridTakesTheTempoLadder() {
        // was a straight hand-over; now a filter mix (no beat match) as for tempos too far apart
        val p = plan(song("a", 120.0, 200.0, 0.9), song("b", 120.0, 180.0, 0.1))
        assertFalse(p.handoff, p.reason)
        assertEquals("filter", p.style)
        assertEquals("next song has no beat grid: a filter mix (no beat match)", p.reason)
    }

    @Test
    fun aPairTooCloseToTheEndEchoesOutBeforeTheHandover() {
        val a = song("a", 120.0, 200.0, 0.9)
        val b = song("b", 120.0, 180.0, 0.9)
        fun plan(a: ForkV2Analysis, b: ForkV2Analysis) = ForkV2PlannerTest.plan(ForkV2Automix.settings(16), a, b, 170.0)
        val p = plan(a, b)
        assertEquals("echo", p.shape, p.reason)
        // (the last bar whose 8 beats of echo still fit before the song's end)
        assertTrue(p.reason!!.startsWith("too close to the end for a blend: an echo out"), p.reason)
        // an echo out the last two times: the hand-over, saying why
        echoHeard()
        echoHeard()
        val h = plan(a, b)
        assertTrue(h.handoff)
        assertTrue(h.reason!!.startsWith("too close to the end for a blend, and no echo out fits"), h.reason)
    }

    @Test
    fun echoOutReachesBack24SecondsAsTheLastTry() {
        // sung over its last 20 s: no unsung catch beat within 12 s of the end; one 21 s back
        val a = song("a", 120.0, 200.0, 0.9)
        val b = song("b", 120.0, 180.0, 0.9)
        a.vocals.add(mask(100.0, 200.0, 180.0, 200.0))
        val g = ForkV2Planner.gridOf(a)!!
        val tg = ForkV2Planner.gridOf(b)
        val none = ForkV2Planner.Sung()
        assertNull(ForkV2Planner.echoOut(a, b, g, tg, 60.0, "x", none))
        val e = assertNotNull(ForkV2Planner.echoOut(a, b, g, tg, 60.0, "x", none, 0, ForkV2Planner.V2_LAST_REACH_SEC))
        assertEquals(178.5, e.mixOutTrackTime, 1e-9)
        assertEquals("x (10 bars earlier, off a sung beat)", e.reason)
    }

    /** versions.md "The muffle's swap", the extension's cases. */
    @Test
    fun theMufflesSwapLeavesABarBothSingOn() {
        fun voice(sung: (Double) -> Boolean) = ForkV2Analysis.VocalWindow().also { w ->
            w.fps = 20.0
            w.curve = FloatArray(4000) { if (sung(it / 20.0)) 0.9f else 0.02f }
        }
        val a = song("a", 120.0, 200.0, 0.9).also { it.vocals.add(voice { true }) }
        fun next(sung: (Double) -> Boolean) = song("b", 120.0, 200.0, 0.9).also { it.introEndSec = 40.0; it.vocals.add(voice(sung)) }
        fun plan(b: ForkV2Analysis) = ForkV2PlannerTest.plan(v2(), a, b, 100.0)
        // both sing from end to end: no clear bar, no drop-in, no echo out
        val last = plan(next { true })
        assertEquals("muffle", last.shape, last.reason)
        assertTrue("last resort" in last.reason!!, last.reason)
        assertEquals(0.5, last.swapAt)
        assertTrue(last.muffleLead > 0)
        // the next song pauses around one or more of the blend's bars: the swap goes there, the earlier one first
        val n = last.bars
        for ((bars, want) in listOf(listOf(n / 2 - 1) to n / 2 - 1, listOf(n / 2 + 1) to n / 2 + 1, listOf(n / 2 - 1, n / 2 + 1) to n / 2 - 1)) {
            val p = plan(next { t -> bars.all { Math.abs(t - (last.mixInTrackTime + it * last.barSec)) > 0.6 } })
            assertEquals("muffle", p.shape, p.reason)
            assertEquals(last.mixInTrackTime, p.mixInTrackTime)
            assertEquals(last.mixOutTrackTime, p.mixOutTrackTime)
            assertEquals(want / n.toDouble(), p.swapAt, "clear bars $bars")
            assertTrue("both sing on" in p.swapMoved!!, p.swapMoved)
            assertFalse("last resort" in p.reason!!, p.reason)
        }
        // heard twice running, it isn't the last resort either
        repeat(2) { ForkV2Moves.heard(last) }
        assertTrue(plan(next { true }).handoff)
    }

    @Test
    fun aShorterFilterMixWhenBothWouldSingAndNoEchoFits() {
        // 25% apart; the playing song sung to its end (no echo out, 12 or 24 s back), the next from 4.5 s:
        // the 8-bar filter mix has both singing over 30% of it, a shorter or earlier one doesn't
        val a = song("a", 120.0, 200.0, 0.9)
        val b = song("b", 150.0, 180.0, 0.9)
        a.vocals.add(mask(100.0, 200.0, 100.0, 200.0))
        b.vocals.add(mask(0.0, 60.0, 4.5, 60.0))
        val p = plan(a, b)
        assertEquals("filter", p.style, p.reason)
        assertTrue(p.bars < ForkV2Planner.FILTER_MAX_BARS, p.reason)
        assertTrue(p.clash <= ForkV2Planner.V2_CLASH_MAX)
        assertTrue(p.reason!!.startsWith("tempos 25% apart (v2 stretches at most 12%): a filter mix (no beat match) ("), p.reason)
        assertTrue(p.reason!!.endsWith(" bars, off a sung line)") || p.reason!!.contains(" earlier, off a sung line)"), p.reason)
    }

    /** "Auto, 16 bars" on tempos too far apart: Auto's own move at that length (editor.md §6 "A length picked is kept"). */
    @Test
    fun aLengthAloneKeepsAutosOwnMove() {
        val ov = ForkV2MixOverride.fromJson(ForkV2Json.parse("""{"v":1,"bars":16}"""))
        val lead = ForkV2PlannerTest.EARLIEST_LEAD
        val p = ForkV2Planner.plan(v2(), "a", "b", song("a", 120.0, 200.0, 0.9), song("b", 150.0, 180.0, 0.9), 200.0, 60.0, 60 + lead, null, ov)
        assertEquals("filter", p.style, p.reason)
        assertEquals("tempos 25% apart (v2 stretches at most 12%): a filter mix (no beat match)", p.reason)
        assertEquals(16, p.bars)
        assertEquals(32.0, p.durationSec, 1e-9) // 16 bars of 2 s, past Auto's own 8
        assertNull(p.warnings)
    }

    /** A drop-in's playing song goes at least 1.5 dB down (automix.js DROP_IN_OUT_DB), measured or not. */
    @Test
    fun aDropInTurnsThePlayingSongDown() {
        // the next song sings from its second bar: a blend would lay two voices over each other, two bars don't
        val a = song("a", 120.0, 200.0, 0.9).also { it.vocals.add(mask(100.0, 200.0, 100.0, 194.5)) }
        val p = plan(a, song("b", 120.0, 180.0, 0.9).also { it.introEndSec = 0.0; it.vocals.add(mask(0.0, 60.0, 2.5, 60.0)) })
        assertEquals("dropin", p.shape, p.reason)
        val t = assertNotNull(p.trim)
        assertEquals(-1.5, t.outDb)
        assertEquals(0.0, t.inDb)
        assertTrue(t.diffDb.isNaN(), "nothing measured")
        // measured: a deeper trim stays, a smaller one becomes 1.5 dB, the next song's is kept
        assertEquals(-3.0, ForkV2Planner.dropInTrim(ForkV2Planner.Trim(3.0, -3.0, 0.0)).outDb)
        val quiet = ForkV2Planner.dropInTrim(ForkV2Planner.Trim(-4.0, 0.0, -4.0))
        assertEquals(listOf(-4.0, -1.5, -4.0), listOf(quiet.diffDb, quiet.outDb, quiet.inDb))
    }

    @Test
    fun musicVideoLoopsOnItsOwnDownbeatsAndMask() {
        val sung = ForkV2Planner.Sung()
        sung.out = arrayOf(doubleArrayOf(100.0, 199.0)) // the song's lyrics: sung to its end (not timed on the video's audio)
        sung.`in` = arrayOf()
        val video = song("a", 120.0, 200.0, 0.9)
        video.musicVideo = true
        // no model downbeats: no constant grid to loop on
        val none = assertNotNull(ForkV2Planner.planLoopMix(video, flat(200.0), song("b", 120.0, 180.0, 0.9), flat(180.0), 100.0, sung))
        assertEquals("no instrumental bars near the end of the playing song (a music video: on its own downbeats only)", none.none)
        // its own downbeats (off the constant grid by 0.25 s) and its own mask (sung until 185 s): the loop sits on
        // those downbeats after the voice, the song's lyrics left out
        video.tailBeats = downbeats(150.25, 198.25)
        video.vocals.add(mask(140.0, 200.0, 140.0, 185.0))
        val lp = assertNotNull(ForkV2Planner.planLoopMix(video, flat(200.0), song("b", 120.0, 180.0, 0.9), flat(180.0), 100.0, sung))
        assertNull(lp.none, lp.none)
        assertEquals("mask", lp.out!!.checkedBy)
        assertEquals(0.0, abs((lp.out!!.loopStart - 150.25) % 2), 1e-9) // a model downbeat, not the grid's (0.5 + 2n)
        assertTrue(lp.out!!.loopStart >= 185)
        // the same song as a song: its lyrics count, and it has no clean bars at its end
        val sungOut = ForkV2Planner.planLoopMix(song("a", 120.0, 200.0, 0.9), flat(200.0), song("b", 120.0, 180.0, 0.9), flat(180.0), 100.0, sung)
        assertEquals("no instrumental bars near the end of the playing song", sungOut?.none)
    }

    @Test
    fun v2LoopMixKeepsEightPercent() {
        val sung = ForkV2Planner.Sung()
        sung.out = arrayOf()
        sung.`in` = arrayOf()
        val lp = assertNotNull(ForkV2Planner.planLoopMix(3, song("a", 120.0, 200.0, 0.9), flat(200.0), song("b", 132.0, 180.0, 0.9), flat(180.0), 100.0, sung))
        assertEquals("tempos 10% apart (a v2 loop mix stretches at most 8%)", lp.none)
        assertEquals(0.12, ForkV2Planner.V2_MAX_STRETCH, 0.0)
        assertEquals(0.08, ForkV2Planner.V2_LOOP_MAX_STRETCH, 0.0)
    }
}
