/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.mix

import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Automix
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2Moves
import fork.automix.plan.ForkV2Planner
import fork.automix.plan.ForkV2Sung
import fork.automix.plan.ForkV2OverrideStore
import fork.automix.plan.ForkV2Transition
import fork.automix.plan.ForkSongSpeed
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The loop mix, measured on two click songs: the bars go round on the beat, nothing clicks, and both ends are the songs themselves. */
class LoopMixTest {
    private val loop = ForkV2MixOverride.fromJson(mapOf("v" to 1.0, "preset" to "loop"))

    /** [ClickSong.analysis] with what a loop needs: the loudness, and that nobody sings. */
    private fun measured(s: ClickSong, id: String): ForkV2Analysis {
        val a = s.analysis(id)
        val step = s.rate / 10
        a.loudnessCurve = ForkV2Analysis.Curve().apply {
            this.step = 0.1
            values = DoubleArray(s.frames / step) { k ->
                10 * log10((k * step until (k + 1) * step).sumOf { s.stereo[2 * it].toDouble() * s.stereo[2 * it] } / step + 1e-12)
            }
        }
        a.vocals = mutableListOf(ForkV2Analysis.VocalWindow().apply { fps = 10.0; curve = FloatArray((s.seconds * 10).toInt()) })
        return a
    }

    private fun plan(a: ClickSong, b: ClickSong) = ForkV2Automix.planBlend("a", "b", measured(a, "a"), measured(b, "b"), a.seconds, 30.0, loop)

    @Test
    fun aSongAtItsPlaylistSpeedGetsABlendAtThatSpeed() {
        val a = ClickSong(120.0, 48_000, 0, 0.21)
        val b = ClickSong(124.0, 44_100, 1, 0.37)
        assertEquals("loop", plan(a, b).plan.style)
        try {
            ForkV2OverrideStore.put("b", "c", ForkV2MixOverride().apply { speedOut = 1.05 })
            ForkSongSpeed.on = true
            ForkSongSpeed.playing(null, "a", "b", null)
            val before = ForkSongSpeed.key("a", "b")
            ForkSongSpeed.playing(null, "a", "b", "c")
            assertNotEquals(before, ForkSongSpeed.key("a", "b"), "a plan made before c came is out of date")
            val slow = plan(a, b)
            assertNotEquals("loop", slow.plan.style)
            assertEquals(1.0 to 1.05, slow.pace to slow.incomingPace)
            assertTrue(slow.plan.warnings.orEmpty().any { "playlist speed" in it })
        } finally {
            ForkSongSpeed.on = false
            ForkV2OverrideStore.clear()
        }
    }

    /** The apps stop showing the mix where its window ends: the outgoing song ends there too, and the hand-over is still to come. */
    @Test
    fun theMixIsOverWhereItsWindowEnds() {
        val a = ClickSong(120.0, 48_000, 0, 0.21)
        val b = ClickSong(124.0, 44_100, 1, 0.37)
        for (t in listOf(plan(a, b), ForkV2Automix.planBlend("a", "b", a.analysis("a"), b.analysis("b"), a.seconds, 30.0, null))) {
            assertEquals(t.mix.out.stopAt, t.overAt, 0.21, t.plan.style)
            assertTrue(t.enterAt < t.overAt, t.plan.style)
            assertTrue(t.overAt < t.mix.`in`.knotT.last() + 0.1, t.plan.style)
        }
    }

    private class Run(val out: FloatArray, val mixer: OnePlayerMixer, val incoming: IncomingSong)

    private fun run(a: ClickSong, b: ClickSong, plan: ForkV2Transition): Run {
        val song = IncomingSong(a.rate, 90.0)
        val mixer = OnePlayerMixer(plan, a.rate, song)
        val from = (mixer.incomingFrom * b.rate).toInt()
        song.begin(from.toDouble() / b.rate, b.rate)
        song.push(b.stereo.copyOfRange(from * 2, ((mixer.incomingUntil + 1) * b.rate).toInt() * 2), ((mixer.incomingUntil + 1) * b.rate).toInt() - from)
        assertTrue(mixer.ready)
        val end = mixer.settledFrame + 3 * a.rate
        val out = FloatArray((end.toInt() + mixer.blockFrames) * 2)
        a.stereo.copyInto(out, 0, 0, mixer.startFrame.toInt() * 2)
        var fed = mixer.listenFrame.toInt()
        val block = FloatArray(mixer.blockFrames * 2)
        while (mixer.position < end) {
            while (mixer.wantsOutgoing()) {
                val n = minOf(777, a.frames - fed)
                if (n <= 0) mixer.endOutgoing() else mixer.listen(fed.toLong(), a.stereo, fed, n)
                fed += n
            }
            val at = mixer.position.toInt()
            mixer.render(block)
            block.copyInto(out, at * 2)
        }
        return Run(out, mixer, song)
    }

    private fun check(name: String, a: ClickSong, b: ClickSong) {
        val plan = plan(a, b)
        assertEquals("loop", plan.plan.style, "$name: $plan")
        val r = run(a, b, plan)
        val m = plan.mix
        val rate = a.rate
        val beats = m.beats!!
        val release = m.out.stopAt - 0.05

        // every beat of the mix clock has a click of each song on it while both are up; a next song at half the tempo
        // has one on every second beat only (between them it plays a noise, which has no exact start)
        fun clickOfB(t: Double) = ((m.`in`.trackAt(t) - b.beatAt(0)) / b.beat).let { abs(it - Math.round(it)) < 0.25 }
        val both = beats.filter { it >= m.t0 + 1 && it <= release - 2.5 && clickOfB(it) }
        val offA = ArrayList<Double>()
        val offB = ArrayList<Double>()
        val apart = ArrayList<Double>()
        for (t in both) {
            val x = clickAt(r.out, 0, rate, m.takeoverSong + t) ?: continue
            val y = clickAt(r.out, 1, rate, m.takeoverSong + t) ?: continue
            offA += (x - m.takeoverSong - t) * 1000
            offB += (y - m.takeoverSong - t) * 1000
            apart += (y - x) * 1000
        }
        val worst = apart.maxOf { abs(it) }
        println("LOOP $name: $plan")
        println(
            "LOOP $name: ${apart.size} beats, B-A mean %+.2f ms, worst %.2f; A off the clock mean %+.2f, B %+.2f; next song playing at %.1f s of %.1f, its player from %.2f s"
                .format(apart.average(), worst, offA.average(), offB.average(), plan.enterAt - m.t0, m.D, plan.incomingCue),
        )
        assertTrue(apart.size >= both.size * 9 / 10, "clicks missing: ${apart.size}")
        assertTrue(worst < 10, "$name: $worst ms apart")

        // the takeover is the song itself, up to the loop's first return
        val first = ((m.out.loopB - 0.1) * rate).toInt()
        val entry = ((m.takeoverSong + m.t0) * rate).toInt()
        assertTrue((r.mixer.startFrame.toInt() * 2 until entry * 2).all { abs(r.out[it] - a.stereo[it]) < 1e-5 })
        assertTrue(first > entry)

        // the end is the next song itself, where the plan has it
        val shift = r.mixer.incomingShift!!
        for (f in r.mixer.settledFrame until r.mixer.position step 7) assertEquals(r.incoming.pcm.left(f + shift), r.out[2 * f.toInt()], 1e-5f)
        val planned = m.`in`.trackAt(r.mixer.position.toDouble() / rate - m.takeoverSong)
        assertEquals(planned, (r.mixer.position + shift).toDouble() / rate, 0.0051)
        // its own player, started at the cue, is there at that moment
        if (plan.incomingCue > 0) assertEquals(planned, plan.incomingCue + r.mixer.position.toDouble() / rate - m.takeoverSong - plan.enterAt, 1e-6)

        // no clicks at the loops' returns: never a steeper step than the songs themselves have
        fun step(x: FloatArray, from: Int, to: Int) = (from + 1 until to).maxOf { max(abs(x[2 * it] - x[2 * it - 2]), abs(x[2 * it + 1] - x[2 * it - 1])) }
        val songs = step(a.stereo, 0, a.frames) + step(b.stereo, 0, b.frames)
        assertTrue(step(r.out, r.mixer.startFrame.toInt(), r.mixer.position.toInt()) <= songs)
        // never silent, never over full scale
        assertTrue(r.out.all { it.isFinite() && abs(it) <= 1f })
        for (w in r.mixer.startFrame.toInt() until r.mixer.settledFrame.toInt() step rate / 5) {
            assertTrue(sqrt((w * 2 until (w + rate / 5) * 2).sumOf { r.out[it].toDouble() * r.out[it] }) > 0.01, "$name: silent at ${w.toDouble() / rate}")
        }
    }

    @Test
    fun bothSongsLoopOnTheBeat() {
        check("120@48k > 124@44.1k", ClickSong(120.0, 48_000, 0, 0.21), ClickSong(124.0, 44_100, 1, 0.37))
        check("128@44.1k > 125@48k", ClickSong(128.0, 44_100, 0, 0.21), ClickSong(125.0, 48_000, 1, 0.37))
        check("94@96k > 100@44.1k", ClickSong(94.0, 96_000, 0, 0.21), ClickSong(100.0, 44_100, 1, 0.37))
        check("174@48k > 88@48k", ClickSong(174.0, 48_000, 0, 0.21), ClickSong(88.0, 48_000, 1, 0.37, bars = 60))
    }

    @Test
    fun aLoopDoesNotGiveTheBlendsReason() {
        val from = measured(ClickSong(120.0, 48_000, 0, 0.21), "a")
        val to = measured(ClickSong(124.0, 44_100, 1, 0.37), "b")
        // both sing where a blend would go, and neither where they loop
        to.introEndSec = 24.0
        fun sung(a: ForkV2Analysis, start: Double) = a.vocals.single().run { for (i in curve.indices) if (i / fps >= start) curve[i] = 1f }
        sung(from, from.durationSec - 10)
        sung(to, 12.0)
        val blend = ForkV2Planner.plan(ForkV2Automix.settings(), "a", "b", from, to, from.durationSec, 30.0, 30.0 + ForkV2Automix.LATCH_LEAD_SEC, null)
        assertNotNull(blend.reason)
        val p = ForkV2Automix.planShown("a", "b", from, to, from.durationSec, 30.0, loop).plan
        assertEquals("loop", p.style)
        assertNull(p.reason)
        assertNull(p.tools)
        assertNull(p.preset)
        assertFalse(p.handoff || p.bridge)
    }

    @Test
    fun theBlendALoopReplacedIsNotHeard() {
        val from = measured(ClickSong(120.0, 48_000, 0, 0.21), "a")
        val to = measured(ClickSong(124.0, 44_100, 1, 0.37), "b")
        ForkV2Moves.clear()
        val blend = ForkV2Planner.plan(ForkV2Automix.settings(), "a", "b", from, to, from.durationSec, 30.0, 30.0 + ForkV2Automix.LATCH_LEAD_SEC, null)
        assertTrue(!blend.tools?.moves.isNullOrEmpty(), "$blend")
        val played = ForkV2Automix.planShown("a", "b", from, to, from.durationSec, 30.0, loop)
        ForkV2Moves.ended(played, played.plan, reachedEnd = true)
        assertEquals(listOf("loop") to listOf(emptyList<String>()), ForkV2Moves.recentMoves() to ForkV2Moves.recentTools())
        ForkV2Moves.clear()
    }

    @Test
    fun aLyricLineLeavesNothingToLoop() {
        val a = ClickSong(120.0, 48_000, 0, 0.21)
        val b = ClickSong(124.0, 44_100, 1, 0.37)
        try {
            ForkV2Sung.remember("b", null, arrayOf(doubleArrayOf(0.0, b.seconds)))
            assertTrue(plan(a, b).plan.style != "loop")
            ForkV2Sung.remember("b", null)
            assertEquals("loop", plan(a, b).plan.style)
        } finally {
            ForkV2Sung.clear()
        }
    }

    @Test
    fun singingLeavesNothingToLoop() {
        val a = ClickSong(120.0, 48_000, 0, 0.21)
        val b = ClickSong(124.0, 44_100, 1, 0.37)
        val sung = measured(b, "b").also { it.vocals[0].curve.fill(1f) }
        assertTrue(ForkV2Automix.planBlend("a", "b", measured(a, "a"), sung, a.seconds, 30.0, loop).plan.style != "loop")
    }
}
