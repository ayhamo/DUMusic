/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import fork.automix.best.BestMix
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Two songs whose beats can't be matched: the change as radio does it, and an echo out in the next song's beat. */
class ForkV2SegueTest {
    @BeforeTest
    fun noHistory() = ForkV2Moves.clear()

    @AfterTest
    fun forget() = ForkV2Moves.clear()

    /** [level]: the song's loudness at a second; [sung]: where it has a voice. */
    private fun song(bpm: Double, sung: List<ClosedFloatingPointRange<Double>>? = null, level: (Double) -> Double = { -10.0 }): ForkV2Analysis {
        val a = ForkV2PlannerTest.song("s$bpm", bpm, SECONDS, 1.0)
        a.firstDownbeatSec = 0.0
        a.tailGrid = null
        a.tailGridKnown = false
        a.introEndSec = 0.0
        fun curve(f: (Double) -> Double) = ForkV2Analysis.Curve().also { c ->
            c.step = 0.1
            c.values = DoubleArray((SECONDS / 0.1).roundToInt()) { f(it * 0.1) }
        }
        a.loudnessCurve = curve(level)
        a.bassCurve = curve { if (level(it) > -30) 1.0 else 0.0 }
        if (sung != null) {
            a.vocals = listOf(0.0, SECONDS - 60).mapTo(ArrayList()) { from ->
                ForkV2Analysis.VocalWindow().also { w ->
                    w.startSec = from
                    w.fps = 10.0
                    w.curve = FloatArray(600) { i -> if (sung.any { from + i / 10.0 in it }) 1f else 0f }
                }
            }
        }
        return a
    }

    /** A next song that opens quietly until [quiet], with no beat there unless [bass]. */
    private fun opens(quiet: Double, bass: Boolean = false, sung: List<ClosedFloatingPointRange<Double>>? = null) =
        song(80.0, sung) { if (it < quiet - 0.01) -25.0 else -10.0 }.also { a ->
            val c = a.bassCurve!!
            if (!bass) c.values = DoubleArray(c.values.size) { if (it * c.step < quiet - 0.01) 0.0 else c.values[it].toDouble() }
        }

    private fun gains(points: Array<DoubleArray>, at: Double) = points.last { it[0] <= at }[1]

    private fun plan(from: ForkV2Analysis, to: ForkV2Analysis, change: ForkV2Planner.Settings.() -> Unit = {}) =
        ForkV2PlannerTest.plan(ForkV2Planner.Settings().apply { version = 3; change() }, from, to, 20.0)

    /** 8 LU a second quieter from [from] on. */
    private fun fades(from: Double) = { t: Double -> if (t < from) -10.0 else -10 - 8 * (t - from) }

    @Test
    fun theNextSongStartsAtFullLevelWhereThePlayingOneHasDropped() {
        val p = plan(song(120.0, level = fades(190.0)), song(80.0))
        assertTrue(p.segue, p.reason)
        assertTrue(p.handoff && !p.fallback)
        assertEquals(191.0, p.mixOutTrackTime, 1.2)
        assertTrue(p.durationSec in 0.6..3.0)
        assertTrue(p.curves!!.`in`["gain"]!!.all { it[0] < 0.1 || it[1] > 0.99 }, "full from the start")
        // it is a hand-over, no effect move
        assertEquals("handoff", ForkV2Moves.moveOf(p))
        assertTrue(p.copy().segue)
    }

    @Test
    fun aSongThatStopsDeadGetsItToo() {
        val from = song(120.0)
        val p = plan(from, song(80.0))
        assertTrue(p.segue, p.reason)
        assertTrue(p.mixOutTrackTime > 199 && p.mixOutTrackTime + p.durationSec <= SECONDS, "${p.mixOutTrackTime} + ${p.durationSec}")
        // and what the players ask lets a mix under 1 s through
        val played = ForkV2Automix.planPlayed("a", "b", from, song(80.0), SECONDS, 30.0, null)!!
        assertTrue(played.plan.segue && played.plan.durationSec < 1, "${played.plan.durationSec} s")
        assertEquals(1.0, played.mix.`in`.gain.at(played.mix.t0 + 0.02), 0.001)
        assertEquals(played.mix.t0, played.enterAt)
    }

    @Test
    fun theNextSongsFirstSoundIsOnTheBeat() {
        for (silent in listOf(0.0, 0.3, 1.2)) for ((bpm, from) in listOf(120.0 to 190.0, 97.0 to 189.3, 133.0 to 190.7)) {
            val p = plan(song(bpm, level = fades(from)), song(bpm * 0.67) { if (it < silent - 0.01) -90.0 else -10.0 })
            assertTrue(p.segue, p.reason)
            val beats = (p.mixOutTrackTime + silent - p.mixInTrackTime) / (60 / bpm)
            assertTrue(abs(beats - round(beats)) < 0.06, "$bpm, $silent s of silence: $beats beats")
        }
    }

    @Test
    fun theLastLineIsSungToItsEnd() {
        val quiet = plan(song(120.0, sung = emptyList(), level = fades(190.0)), song(80.0))
        val sings = plan(song(120.0, sung = listOf(180.0..192.4), level = fades(190.0)), song(80.0))
        assertTrue(quiet.segue && sings.segue, sings.reason)
        assertTrue(quiet.mixOutTrackTime < 192.1 && sings.mixOutTrackTime >= 192.3, "${quiet.mixOutTrackTime}, ${sings.mixOutTrackTime}")
    }

    @Test
    fun whereItWouldLeaveAHoleOrALengthIsPickedTheOldLadderPlays() {
        val from = song(120.0, level = fades(190.0))
        assertFalse(plan(from, song(80.0) { if (it < 8) -25.0 else -10.0 }).segue, "a next song that is quiet for long")
        assertFalse(plan(from, song(80.0)) { pinned = 8; bars = 8 }.segue, "a length picked")
        assertFalse(plan(from, song(122.0)).segue, "songs that can be matched")
        assertFalse(plan(from.copy().also { it.loudnessCurve = null }, song(80.0)).segue, "no loudness")
    }

    /** Both sing to the end of the one and from the start of the other, and the next song starts too quietly for a radio change. */
    @Test
    fun anEchoRepeatsInTheNextSongsBeat() {
        var seen = 0
        for (bpm in listOf(80.0, 88.0, 150.0, 165.0)) {
            val from = song(120.0, sung = listOf(140.0..185.35, 186.1..SECONDS))
            val p = plan(from, song(bpm, sung = listOf(0.0..60.0)) { if (it < 8) -20.0 else -10.0 })
            val e = p.echo ?: continue
            seen++
            assertTrue(listOf(0.5, 1.0, 2.0).any { abs(e.delaySec / (60 / bpm) - it) < 1e-6 }, "$bpm: ${e.delaySec}")
            assertEquals(e.fromSec, e.preSec + e.delaySec, 1e-6)
            assertEquals(p.durationSec, e.beats * e.delaySec, 1e-6)
            assertTrue(e.feedSec <= e.delaySec + 1e-6)
            assertEquals(0.5, e.fromSec, 1e-6, "the beat before the last is sung: only the last one is fed")
            val hz = p.curves!!.out["highpassHz"]!!
            assertEquals(20.0, hz[0][1])
            assertTrue(hz.all { it[0] < 0.1 || it[1] == 200.0 }, "the echo has no bass under the next song")
        }
        assertTrue(seen >= 3, "only $seen of 4 pairs got an echo")
    }

    @Test
    fun aQuietOpeningPlaysUnderTheEndOfThePlayingSong() {
        for (quiet in listOf(4.0, 8.0, 13.0)) {
            val p = plan(song(120.0), opens(quiet))
            assertTrue(p.segue && p.handoff, p.reason)
            val fullAt = p.mixOutTrackTime + quiet - p.mixInTrackTime
            // 2 s before it by averages that see the full part about a second ahead
            assertTrue(fullAt > 197 && fullAt < 199.5, "$quiet s: full at $fullAt")
            val out = p.curves!!.out["gain"]!!
            assertTrue(gains(out, p.leadSec - 0.2) > 0.99 && gains(out, p.durationSec) < 0.01, "the playing song's fade")
            val into = p.curves!!.`in`["gain"]!!
            assertTrue(into.all { it[0] < 0.015 || it[1] > 0.99 }, "never held back")
            assertTrue(p.mixOutTrackTime + p.durationSec <= SECONDS)
            assertEquals(p.leadSec, p.copy().leadSec)
        }
    }

    /** What the players are told: the old song at full level till its fade, and the song shown until about then. */
    @Test
    fun theOldSongStaysTheOneShownWhileTheNextOpensQuietly() {
        val t = ForkV2Automix.planPlayed("a", "b", song(120.0), opens(8.0), SECONDS, 30.0, null)!!
        val m = t.mix
        assertTrue(t.plan.leadSec > 8, t.plan.reason)
        assertEquals(1.0, m.`in`.gain.at(m.t0 + 0.02), 0.001)
        assertEquals(1.0, m.out.gain.at(m.t0 + t.plan.leadSec - 0.1), 0.001)
        assertEquals(m.t0 + t.plan.durationSec - 1.5, t.enterAt, 0.95)
        assertTrue(t.enterAt <= m.t0 + t.plan.durationSec - 1.5 + 1e-9 && t.enterAt > m.t0 + t.plan.leadSec - 1)
        assertEquals(t.plan.mixInTrackTime + t.enterAt - m.t0, t.incomingCue, 1e-6)
    }

    @Test
    fun notAnOpeningThatIsTooLongOrHasABeatOrIsSungOverTheLastLine() {
        val from = song(120.0, sung = listOf(150.0..199.0))
        for (next in listOf(opens(20.0), opens(8.0, bass = true), opens(8.0, sung = listOf(0.0..8.0)))) assertEquals(0.0, plan(from, next).leadSec)
        assertTrue(plan(from, opens(8.0, sung = listOf(20.0..60.0))).leadSec > 8)
        // nor under a song that has gone quiet itself
        assertEquals(0.0, plan(song(120.0) { if (it < 170) -10.0 else -28.0 }, opens(8.0)).leadSec)
    }

    @Test
    fun aQuietOpeningMovedByHandKeepsItsKindUntilTheOpeningIsSkipped() {
        val from = song(120.0)
        val next = opens(8.0)
        val own = plan(from, next)
        fun move(out: Double, into: Double = own.mixInTrackTime, earliest: Double = 25.0) = ForkV2Planner.plan(
            ForkV2Planner.Settings().apply { version = 3 }, "a", "b", from, next, SECONDS, earliest - 5, earliest, null,
            ForkV2MixOverride().apply {
                this.out = ForkV2MixOverride.Position(null, 0, 0, out)
                `in` = ForkV2MixOverride.Position(null, 0, 0, into)
            },
        )
        val at = own.mixOutTrackTime
        assertEquals(listOf(at - 3, own.leadSec), move(at - 3).let { listOf(it.mixOutTrackTime, it.leadSec) })
        // later than its own place, with the playing song already past that
        assertEquals(own.leadSec, move(at + 0.2, earliest = at + 0.1).leadSec)
        val skipped = move(at, 20.0)
        assertTrue(skipped.handoff && !skipped.segue && skipped.leadSec == 0.0, skipped.reason)
        assertEquals(own.durationSec, skipped.durationSec)
        assertTrue(skipped.curves!!.out["gain"]!!.any { it[0] < own.durationSec * 0.6 && it[1] < 0.8 }, "the playing song fades from the start")
    }

    @Test
    fun theNextSongIsAtFullLevelWithin15MsHoweverLongTheChange() {
        val p = plan(song(120.0), opens(13.0))
        val (rise, fall) = ForkV2Curves.fadeGains(p, p.durationSec)
        assertEquals(rise.size, fall.size)
        assertEquals(1f, rise[kotlin.math.ceil(0.015 / (p.durationSec / (rise.size - 1))).toInt()])
    }

    @Test
    fun atAPlaylistSpeedTheFullPartStillComesJustBeforeTheEnding() {
        val p = plan(song(120.0), opens(8.0)) { speedOut = 1.05; speedIn = 0.96 }
        assertTrue(p.leadSec > 0, p.reason)
        val full = p.mixOutTrackTime + (8 - p.mixInTrackTime) / 0.96 * 1.05
        assertTrue(full > 197 && full < 199.5, "full at $full")
        assertTrue(p.mixOutTrackTime + p.durationSec * 1.05 <= SECONDS)
    }

    /** Its length is the mix's seconds: at another speed the songs play more or less of themselves in it. */
    @Test
    fun movedByHandAtAPlaylistSpeedItStillEndsInsideTheSong() {
        for (speed in listOf(1.1, 0.9)) {
            val s = ForkV2Planner.Settings().apply { version = 3; speedOut = speed }
            fun placed(out: Double) = ForkV2Planner.plan(s, "a", "b", song(120.0), opens(8.0), SECONDS, 20.0, 25.0, null, ForkV2MixOverride().apply { this.out = ForkV2MixOverride.Position(null, 0, 0, out) })
            val last = placed(199.9)
            assertTrue(last.leadSec > 0, last.reason)
            assertEquals(SECONDS - 0.1, last.mixOutTrackTime + last.durationSec * speed, 1e-6)
            assertEquals(last.mixOutTrackTime, ForkV2EditorGeometry.windowLimits(last, song(120.0), opens(8.0), 25.0).outHi, 1e-6)
        }
    }

    /** Its faders fit its own length only: drawn on, it starts from the plain fade, or the old song would never fade. */
    @Test
    fun drawnOnAQuietOpeningStartsFromTheFade() {
        val p = plan(song(120.0), opens(8.0))
        assertTrue(p.leadSec > 0 && p.curves != null, p.reason)
        assertTrue(!ForkV2Cues.autoLanes(ForkV2MixOverride(), p, null))
        assertTrue(ForkV2Cues.autoLanes(ForkV2MixOverride(), plan(song(120.0, level = fades(190.0)), song(80.0)), null))
        assertEquals("smooth", ForkV2EditorGeometry.lanesNow(null)[0])
    }

    @Test
    fun aQuietOpeningThatNoLongerFitsGivesWayToWhatAutoDoes() {
        val from = song(120.0)
        fun placed(earliest: Double) = ForkV2Planner.plan(
            ForkV2Planner.Settings().apply { version = 3 }, "a", "b", from, opens(8.0), SECONDS, earliest - 5, earliest, null,
            ForkV2MixOverride().apply { out = ForkV2MixOverride.Position(null, 0, 0, 185.0) },
        )
        assertTrue(placed(180.0).leadSec > 0)
        assertEquals(0.0, placed(196.0).leadSec)
        // so does any other hand-over: planned as if nothing had been placed
        val late = ForkV2Planner.plan(
            ForkV2Planner.Settings().apply { version = 3 }, "a", "b", from, song(80.0), SECONDS, 193.0, 198.0, null,
            ForkV2MixOverride().apply { out = ForkV2MixOverride.Position(null, 0, 0, 185.0) },
        )
        val now = ForkV2Planner.plan(ForkV2Planner.Settings().apply { version = 3 }, "a", "b", from, song(80.0), SECONDS, 193.0, 198.0, null)
        assertEquals(now.style to now.durationSec, late.style to late.durationSec, late.reason)
        // nor does a next song shorter than the change get one
        assertEquals(0.0, plan(from, opens(8.0).also { it.durationSec = 9.0 }).leadSec)
    }

    @Test
    fun movedByHandItIsStillTheSameShortChange() {
        val from = song(120.0, level = fades(190.0))
        val own = plan(from, song(80.0))
        fun placed(out: Double?, into: Double?, next: ForkV2Analysis = song(80.0), change: ForkV2MixOverride.() -> Unit = {}) = ForkV2Planner.plan(
            ForkV2Planner.Settings().apply { version = 3 }, "a", "b", from, next, SECONDS, 20.0, 25.0, null,
            ForkV2MixOverride().apply {
                out?.let { this.out = ForkV2MixOverride.Position(null, 0, 0, it) }
                into?.let { `in` = ForkV2MixOverride.Position(null, 0, 0, it) }
                change()
            },
        )
        val at = own.mixOutTrackTime - 0.01
        val moved = placed(at, 0.5)
        assertTrue(moved.segue, moved.reason)
        assertEquals(listOf(at, own.durationSec, 0.5), listOf(moved.mixOutTrackTime, moved.durationSec, moved.mixInTrackTime))
        assertTrue(moved.curves!!.`in`["gain"]!!.all { it[0] < 0.1 || it[1] > 0.99 }, "full from the start")
        // held by the song's end, on no downbeat; a place that has played is the planner's own
        assertEquals(SECONDS - 0.1 - own.durationSec, placed(199.9, null).mixOutTrackTime, 1e-9)
        assertEquals(own.mixOutTrackTime, placed(10.0, null).mixOutTrackTime, 1e-9)
        // a straight hand-over too: this song has no beat grid at its end
        val loose = from.copy().also { it.gridConfidence = 0.0 }
        val straight = ForkV2Planner.plan(
            ForkV2Planner.Settings().apply { version = 3 }, "a", "b", loose, song(80.0), SECONDS, 20.0, 25.0, null,
            ForkV2MixOverride().apply { out = ForkV2MixOverride.Position(null, 0, 0, 180.0) },
        )
        assertTrue(straight.handoff && straight.mixOutTrackTime == 180.0, straight.reason)
        // with a length, a preset or a beat match picked it is another mix
        assertTrue(placed(180.0, null) { bars = 4 }.let { !it.segue && it.durationSec > 3 })
        assertFalse(placed(180.0, null) { preset = "blend" }.segue)
        assertFalse(placed(180.0, null) { beatMatch = "off" }.segue)
        // nor can it play cue jumps or a late start: the plain fade, as before
        assertFalse(placed(180.0, null) { cuesOut = arrayOf(doubleArrayOf(0.5, 100.0)) }.handoff)
        assertFalse(placed(180.0, null) { cuesIn = arrayOf(doubleArrayOf(0.5, 100.0)) }.handoff)
        assertFalse(placed(180.0, 0.5) { `in`!!.delaySec = 0.2 }.handoff)
        // the overview lets it go exactly as far as the planner does
        val latest = ForkV2EditorGeometry.windowLimits(own, from, song(80.0), 25.0).outHi
        assertEquals(SECONDS - 0.1 - own.durationSec, latest, 1e-9)
        assertEquals(latest, placed(latest, null).mixOutTrackTime, 1e-9)
    }

    /** The next song's beat is a little longer than this one's: two beats back are fed, with a pause after each repeat. */
    @Test
    fun aLongerBeatStartsTwoBeatsBack() {
        val from = song(120.0, sung = listOf(140.0..184.85, 186.1..SECONDS))
        val e = plan(from, song(100.0, sung = listOf(0.0..60.0)) { if (it < 8) -20.0 else -10.0 }).echo!!
        assertEquals(listOf(0.6, 1.0, 0.4, 0.5), listOf(e.delaySec, e.fromSec, e.preSec, e.feedSec).map { round(it * 1e6) / 1e6 })
    }

    @Test
    fun bestMixCountsItAsAFilterMix() {
        assertEquals(12.0, BestMix.planCost("a", "b", song(120.0, level = fades(190.0)), song(80.0)))
    }

    private companion object {
        const val SECONDS = 200.0
    }
}
