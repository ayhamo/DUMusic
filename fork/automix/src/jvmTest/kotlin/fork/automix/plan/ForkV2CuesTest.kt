/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Cue jumps in saved mixes, as the extension's scripts/test_automix_plan.mjs has them. */
class ForkV2CuesTest {
    @BeforeTest
    @AfterTest
    fun clear() = ForkV2Moves.clear()

    private fun override(json: String) = ForkV2MixOverride.fromJson(ForkV2Json.parse(json))

    private fun ForkV2MixOverride.json() = ForkV2Json.write(toJson())

    private fun list(cues: Array<DoubleArray>?) = cues?.map { it.toList() }

    private fun song(bpm: Double, dur: Double) =
        ForkV2Analysis().apply {
            this.bpm = bpm
            beatIntervalSec = 60 / bpm
            firstDownbeatSec = 0.4
            gridConfidence = 1.0
            durationSec = dur
            energyCurve = DoubleArray(25) { 1.0 }
            energy = 1.0
            introEndSec = 0.0
            outroStartSec = dur - 20
            tailGridKnown = false
        }

    /** 120 BPM, 200 s, no one sings; [drop]: its bass and level go up there. */
    private fun toolSong(drop: Double? = null) =
        song(120.0, 200.0).apply {
            introEndSec = drop ?: 0.0
            keyName = "C major"
            keyConfidence = 0.9
            loudnessCurve = ForkV2Analysis.Curve().also { c -> c.start = 0.0; c.step = 0.1; c.values = DoubleArray(2000) { if (it / 10.0 < (drop ?: 0.0)) -16.0 else -10.0 } }
            bassCurve = ForkV2Analysis.Curve().also { c -> c.start = 0.0; c.step = 0.25; c.values = DoubleArray(800) { if (it / 4.0 < (drop ?: 0.0)) 0.4 else 0.6 } }
            vocals = mutableListOf(ForkV2Analysis.VocalWindow().also { w -> w.startSec = 0.0; w.fps = 20.0; w.curve = FloatArray(4000) { 0.02f } })
        }

    private fun plan(a: ForkV2Analysis, b: ForkV2Analysis, ov: ForkV2MixOverride?, pos: Double = 20.0, earliest: Double = pos + 4.5, speed: Double = 1.0) =
        ForkV2Planner.plan(ForkV2Automix.settings().also { it.speedOut = speed; it.speedIn = speed }, "a", "b", a, b, a.durationSec, pos, earliest, null, ov)

    private val lanes = """"lanes":{"volume":"overlap","eq":"none","effect":"none"}"""

    @Test
    fun theNextSongsJumpsAreKeptListedAndPlayed() {
        val o = override("""{"preset":"custom","bars":8,$lanes,"window":{"out":{"sec":54.1},"in":{"sec":145.8}},"cues":{"in":[[13,37,4],[0.5,145.8,1.7144],[0.52,3],[200,1],["x",2]]}}""")!!
        assertTrue(""""cues":{"in":[[0.5,145.8,1.714],[13,37]]}""" in o.json(), o.json())
        assertTrue("cues" !in override("""{"preset":"rise","cues":{"in":[]}}""")!!.json())
        assertNotNull(override("""{"cues":{"in":[[1,2]]}}"""), "jumps alone are an edit")
        assertNull(override("""{"preset":"loop","cues":{"in":[[1,2]]}}""")!!.cuesIn)
        val longer = ForkV2EditorGeometry.edited(o, false) { bars = 16 }!!
        assertEquals(list(o.cuesIn), list(longer.cuesIn))
        val was = o.copy().also { it.cuesIn = null }
        assertTrue("B cues: none → 0.5 s: B 145.8 s looping 1.714 s, 13 s: B 37 s" in ForkV2MixFile.mixChanges(was, o), "${ForkV2MixFile.mixChanges(was, o)}")
        val a = song(140.0, 263.0)
        val b = song(140.0, 202.0)
        val p = plan(a, b, override("""{"preset":"custom","bars":8,$lanes,"beatMatch":"sync","gridBpm":140,"window":{"out":{"sec":54.1},"in":{"sec":145.8}},"cues":{"in":[[0.5,145.8,1.714],[13,37],[40,90]]}}"""))
        assertEquals("blend", p.style)
        assertEquals(listOf(listOf(0.5, 145.8, 1.714), listOf(13.0, 37.0)), list(p.cuesIn))
        assertTrue(p.warnings!!.any { it.startsWith("1 of B's cue jumps lie outside the mix (") }, "${p.warnings}")
        val off = plan(a, b, o.copy().also { it.beatMatch = "off"; it.gridBpm = 140.0 })
        assertEquals("crossfade", off.style)
        assertEquals(list(o.cuesIn), list(off.cuesIn))
        assertTrue(off.warnings.orEmpty().none { "cue jumps" in it }, "${off.warnings}")
        assertNull(plan(a, b, was).cuesIn)
    }

    @Test
    fun aJumpMaySetTheNextSongsSpeed() {
        val o = override("""{"preset":"custom","bars":8,$lanes,"beatMatch":"sync","gridBpm":140,"window":{"out":{"sec":54.1},"in":{"sec":60}},"cues":{"out":[[3,52,1,1.2]],"in":[[2,70,1,1.05661],[4,80,null,3],[6,90],[8,100,2,1.0366]]}}""")!!
        assertTrue(""""cues":{"out":[[3,52,1]],"in":[[2,70,1,1.0566],[4,80],[6,90],[8,100,0,1.0366]]}""" in o.json(), o.json())
        val was = o.copy().also { it.cuesIn = null }
        assertTrue(ForkV2MixFile.mixChanges(was, o).any { "2 s: B 70 s looping 1 s at x1.0566, 4 s: B 80 s, 6 s: B 90 s, 8 s: B 100 s at x1.0366" in it }, "${ForkV2MixFile.mixChanges(was, o)}")
        // on the plan each jump says the speed it plays at
        val p = plan(song(140.0, 263.0), song(140.0, 202.0), o)
        assertEquals("blend", p.style)
        assertEquals(listOf(listOf(2.0, 70.0, 1.0, 1.0566), listOf(4.0, 80.0, 0.0, 1.0566), listOf(6.0, 90.0, 0.0, 1.0566), listOf(8.0, 100.0, 0.0, 1.0366)), list(p.cuesIn))
        val m = ForkV2Mix.blend(p, "a", "b", 263.0)
        val b = m.`in`
        for ((t, rate) in listOf(1.0 to p.rate, 3.0 to 1.0566, 7.0 to 1.0566, 8.5 to 1.0366, p.durationSec - 0.1 to 1.0366)) assertEquals(rate, b.rateAt(m.t0 + t), 1e-9, "at $t")
        assertEquals(100 + (p.durationSec - 8) * 1.0366, b.trackAt(m.t0 + p.durationSec), 1e-6)
        // the way back to its own speed starts from the last one's, without a step
        val after = (0..40).map { b.rateAt(m.t0 + p.durationSec + 0.01 + it * 0.25) }
        assertEquals(1.0366, after[0], 1e-9)
        assertTrue(after.zipWithNext().all { (x, y) -> y <= x && x - y < 0.003 }, "$after")
        assertEquals(1.0, b.rateAt(m.elementAt), 1e-9)
    }

    @Test
    fun theNextSongsEffectsGoBackToRestAfterTheWindow() {
        val p = plan(song(140.0, 263.0), song(140.0, 202.0), override("""{"preset":"custom","bars":8,"lanes":{"volume":"overlap","eq":{"unit":"beat","out":{},"in":{"bass":[[0,-54],[32,-12]],"high":[[0,0],[32,-9]]}},"effect":{"unit":"beat","out":{},"in":{"lp":[[0,400],[32,3000]]}}},"beatMatch":"sync","gridBpm":140}"""))
        val m = ForkV2Mix.blend(p, "a", "b", 263.0)
        val end = m.t0 + m.D
        for ((lane, rest) in listOf(m.`in`.lowDb to 0.0, m.`in`.highDb to 0.0, m.`in`.lpHz to 20000.0)) {
            val held = lane.at(end)
            assertTrue(held < rest - 1, "ends at $held")
            assertTrue(lane.at(end + 0.03) > held && lane.at(end + 0.03) < rest, "not in one step")
            assertEquals(rest, lane.at(end + 0.061), 1e-9)
        }
    }

    @Test
    fun theMixInMayLieAFirstJumpBeforeTheSongsEnd() {
        fun near(cues: String) = override("""{"preset":"custom","bars":8,$lanes,"beatMatch":"sync","gridBpm":140,"window":{"out":{"sec":102.6},"in":{"sec":146.84}}$cues}""")
        val a = song(140.0, 204.0)
        val b = song(140.0, 159.0)
        val p = plan(a, b, near(""","cues":{"in":[[10.15,6.15]]}"""))
        assertEquals(146.84, p.mixInTrackTime, 1e-9)
        assertTrue(plan(a, b, near("")).mixInTrackTime < 146)
        assertEquals(159 - 0.3 - 10.15 * p.rate, ForkV2EditorGeometry.windowLimits(p, a, b, 24.5).inHi, 1e-9)
        val fast = plan(song(100.0, 200.0), song(103.0, 200.0), override("""{"bars":16,"window":{"in":{"sec":199.5}},"cues":{"in":[[6,10]]}}"""))
        assertTrue(fast.outRate > 1 && fast.mixInTrackTime + 6 * fast.rate <= 200 - 0.3 + 1e-9, "$fast")
    }

    @Test
    fun thePlayingSongsJumpsAreKeptListedAndPlayed() {
        val o = override("""{"preset":"custom","bars":8,$lanes,"window":{"out":{"sec":60}},"cues":{"out":[[3,52.94,1.7144],[0,54.22,0.4286],[3.01,9],[-1,5]]}}""")!!
        assertEquals(listOf(listOf(0.0, 54.22, 0.429), listOf(3.0, 52.94, 1.714)), list(o.cuesOut))
        assertTrue("A cues: none → 0 s: A 54.22 s looping 0.429 s, 3 s: A 52.94 s looping 1.714 s" in ForkV2MixFile.mixChanges(o.copy().also { it.cuesOut = null }, o))
        val a = song(140.0, 263.0)
        val b = song(140.0, 202.0)
        val sync = o.copy().also { it.beatMatch = "sync"; it.gridBpm = 140.0; it.cuesOut = o.cuesOut!! + doubleArrayOf(90.0, 3.0) }
        val p = plan(a, b, sync)
        assertEquals("blend", p.style)
        assertEquals(list(o.cuesOut), list(p.cuesOut))
        assertNull(p.cuesIn)
        assertTrue(p.warnings!!.any { it.startsWith("1 of A's cue jumps lie outside the mix (") }, "${p.warnings}")
        assertEquals(list(o.cuesOut), list(plan(a, b, o.copy().also { it.beatMatch = "off" }).cuesOut))
        // a mix file gives the same jumps back
        val song = { id: String -> ForkV2MixFile.Song(id, null, null) }
        val mixes = listOf(ForkV2MixFile.Mix(song("aaaaaaaaaaa"), song("bbbbbbbbbbb"), o))
        assertEquals(o.json(), ForkV2MixFile.read(ForkV2MixFile.write(mixes)).mixes.single().override.json())
    }

    @Test
    fun theLoopingLaneRepeatsUpToTheFirstJump() {
        val o = override("""{"preset":"custom","bars":8,"lanes":{"volume":"overlap","eq":"none","effect":"none","looping":"loop4"},"beatMatch":"sync","gridBpm":120,"window":{"out":{"sec":60.4}},"cues":{"out":[[6,40.4]]}}""")
        val p = plan(song(120.0, 200.0), song(120.0, 200.0), o)
        assertEquals(2.0, p.loopSec)
        val t = ForkV2Transition(p, ForkV2Mix.blend(p, "a", "b", 200.0))
        assertEquals(0.0, t.loopSongSec)
        for ((at, s) in listOf(1.0 to 61.4, 3.0 to 61.4, 5.5 to 61.9, 7.0 to 41.4)) assertEquals(s, t.mix.out.trackAt(t.mix.t0 + at), 1e-6, "at $at")
    }

    @Test
    fun aSavedBuildUpPlaysAsSavedOrAutoBuildsItAgain() {
        val a = toolSong()
        val b = toolSong(32.4)
        for (bars in listOf(4, 8, 16)) {
            ForkV2Moves.clear()
            val p = plan(a, b, override("""{"bars":$bars}"""))
            assertTrue(p.tools?.build == true, "$p")
            val saved = ForkV2MixOverride().also(::fromBuild)
            ForkV2Cues.edited(null, saved, ForkV2Cues.Edit(preset = true), p, ForkV2EditorGeometry.editorGrid(a, true), ForkV2EditorGeometry.editorGrid(b, false))
            val pick = ForkV2MixOverride.fromJson(ForkV2Json.parse(saved.json()))!!
            val again = plan(a, b, pick)
            assertEquals(list(p.cuesOut), list(again.cuesOut), "$bars bars")
            assertEquals(0.0, again.trim?.outDb ?: 0.0)
            assertNull(again.warnings)
            val fast = plan(a, b, pick, speed = 1.05)
            assertTrue(ForkV2Cues.NO_ROLL in fast.warnings!!, "${fast.warnings}")
            val c = fast.cuesOut!!
            assertEquals(fast.durationSec, 2 * c[c.size - 1][0] - c[c.size - 2][0], 0.01)
            val late = plan(a, b, pick, pos = p.mixOutTrackTime - 1, earliest = p.mixOutTrackTime + 3)
            assertNull(late.cuesOut)
            assertTrue(ForkV2Cues.NO_ROLL in late.warnings!!, "${late.warnings}")
        }
    }

    private fun fromBuild(o: ForkV2MixOverride) {
        o.preset = "custom"
        for (k in listOf("volume", "eq", "effect")) o.setLane(k, if (k == "volume") "smooth" else "none")
    }

    @Test
    fun theFirstEditKeepsTheRollAndLaterOnesMoveOrDropIt() {
        val a = toolSong()
        val b = toolSong(32.4)
        val p = plan(a, b, override("""{"bars":8}"""))
        val outGrid = ForkV2EditorGeometry.editorGrid(a, true)
        val inGrid = ForkV2EditorGeometry.editorGrid(b, false)
        val roll = list(p.cuesOut)!!
        fun at(sec: Double) = ForkV2EditorGeometry.positionOf(sec, outGrid, false, false)
        fun edit(was: ForkV2MixOverride?, e: ForkV2Cues.Edit, change: ForkV2MixOverride.() -> Unit) =
            ForkV2EditorGeometry.edited(was, e.preset) { change(); ForkV2Cues.edited(was, this, e, p, outGrid, inGrid) }
        val window = ForkV2Cues.Edit(window = true)
        val moved = edit(null, window) { out = at(p.mixOutTrackTime + 1); `in` = ForkV2EditorGeometry.positionOf(p.mixInTrackTime, inGrid, false, false) }!!
        assertEquals("custom", moved.preset)
        assertEquals(p.bars, moved.bars)
        assertEquals(roll.map { listOf(it[0], Math.round((it[1] + 1) * 1e3) / 1e3, it[2]) }, list(moved.cuesOut))
        val lane = edit(null, ForkV2Cues.Edit(preset = true)) { fromBuild(this) }!!
        assertEquals(roll, list(lane.cuesOut))
        assertEquals(p.mixOutTrackTime, lane.out!!.sec, 1e-3)
        assertEquals("smooth", lane.volume)
        val back = edit(lane, window) { out = at(lane.out!!.sec - 0.01) }!!
        assertEquals(roll[0][1] - 0.01, back.cuesOut!![0][1], 1e-6)
        assertEquals(roll, list(edit(lane, window) { `in` = at(1.0) }!!.cuesOut), "the next song moved: the roll stays")
        val auto = edit(lane, ForkV2Cues.Edit(preset = true)) { preset = null }!!
        assertEquals("""{"v":1,"bars":${p.bars}}""", auto.json())
        assertEquals("""{"v":1,"bars":16}""", edit(lane, ForkV2Cues.Edit(bars = true)) { bars = 16 }!!.json())
        assertEquals("""{"v":1,"bars":${p.bars},"beatMatch":"off"}""", edit(lane, ForkV2Cues.Edit(beatMatch = true)) { beatMatch = "off" }!!.json())
        assertEquals(roll, list(edit(lane, ForkV2Cues.Edit(beatMatch = true)) { beatMatch = null }!!.cuesOut), "the same one: nothing changes")
        // other jumps, a mix file's, stay as they are
        val dj = override("""{"preset":"custom","bars":8,$lanes,"window":{"out":{"sec":79}},"cues":{"out":[[4,85.3,2]]}}""")!!
        assertEquals(list(dj.cuesOut), list(edit(dj, ForkV2Cues.Edit(bars = true)) { bars = 4 }!!.cuesOut))
        assertEquals(list(dj.cuesOut), list(edit(dj, window) { out = at(80.0) }!!.cuesOut))
    }

    /** Its own lanes read back play what it played: the chopped fader, the echo, the bass on the drop. */
    @Test
    fun aBuildUpsLanesPlayAsItDid() {
        val a = toolSong()
        val b = toolSong(32.4)
        val p = plan(a, b, override("""{"bars":8}"""))
        val o = ForkV2MixOverride().also {
            it.preset = "custom"
            ForkV2Cues.autoLanes(it, p, ForkV2EditorGeometry.editorGrid(a, true))
            it.preset = null
        }
        ForkV2Cues.edited(null, o, ForkV2Cues.Edit(window = true), p, ForkV2EditorGeometry.editorGrid(a, true), ForkV2EditorGeometry.editorGrid(b, false))
        val again = plan(a, b, ForkV2MixOverride.fromJson(ForkV2Json.parse(o.json())))
        assertEquals(p.mixOutTrackTime, again.mixOutTrackTime, 1e-3)
        assertEquals(p.durationSec, again.durationSec, 1e-6)
        for ((was, now) in listOf(p.curves!!.out to again.curves!!.out, p.curves!!.`in` to again.curves!!.`in`)) {
            for ((key, pts) in was) {
                if (key == "rate") continue
                var t = 0.05
                while (t < p.durationSec) {
                    // (a chop's edge may lie some ms off)
                    val near = listOf(-0.012, 0.0, 0.012).minOf { d -> kotlin.math.abs(ForkV2DrawEditor.norm(key, ForkV2EditorGeometry.curveAt(pts, t + d, key.endsWith("Hz"), 0.0)) - ForkV2DrawEditor.norm(key, ForkV2EditorGeometry.curveAt(now[key], t, key.endsWith("Hz"), 0.0))) }
                    assertTrue(near < 0.03, "$key at $t is $near off")
                    t += 0.05
                }
            }
        }
        assertEquals(p.curves!!.fxTime?.get(0) ?: 0.0, again.curves!!.fxTime?.get(0) ?: 0.0, 1e-3)
    }
}
