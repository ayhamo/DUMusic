/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The extension's "Spotify mix exports" and seconds-only confirm tests (spotify-mixes.md, mix-file.md rule 5), case for case. */
class ForkV2SpotifyMixTest {

    private fun t(id: String, title: String, yt: String?) =
        """{"uri":"spotify:track:$id",${if (yt != null) "\"youtubeVideoId\":\"$yt\"," else ""}"title":"$title","artists":["X","Y"],"durationMs":400000}"""

    private val s1 = t("a", "All The Stars", "rCwSRV7P6hY")
    private val s2 = t("b", "Wild Thoughts", "0X3Y2m9wj5c")
    private val s3 = t("c", "Interlude", "JGwWNGJdvx8")
    private val s4 = t("d", "Gone", null)

    // BUDGET's first mix: 4 bars from 218.142 s, a drawn eq on A (low knob to 0 at the end)
    private fun mix1(extra: String = "", index: Int = 1, from: String = s1, to: String = s2) =
        """{"index":$index,"from":$from,"to":$to,"fromStartMs":218142,"durationMs":9919,"bars":4,"fromBpm":98$extra,"style":{"volume":7,"eq":4,"filter":0},""" +
            """"curves":{"eq":{"from":{"low":[{"start":0,"end":0.5,"points":[[0,0.5],[1,0.5]]},{"start":0.5,"end":1,"points":[[0,0.5],[1,0]]}]}}}}"""

    // a straight cut in Spotify (1 ms, no start)
    private val mix2 = """{"index":2,"from":$s2,"to":$s3,"durationMs":1,"style":{}}"""

    // a song with no YouTube id
    private fun mix3(to: String = s4) = """{"index":3,"from":$s3,"to":$to,"fromStartMs":1000,"durationMs":8000,"bars":0,"style":{"volume":10,"eq":11,"filter":9,"fx":2}}"""

    private fun export(version: Int = 3, vararg mixes: String = arrayOf(mix1(), mix2, mix3())) =
        """{"format":"spotify-mix-export","version":$version,"playlist":{"name":"Test","tracks":[$s1,$s2,$s3]},"mixes":[${mixes.joinToString(",")}]}"""

    private fun window(o: ForkV2MixOverride) = ForkV2Json.write(o.toJson()["window"])

    @Test
    fun spotifyMixExportsImportDirectly() {
        val r = ForkV2MixFile.read(export())
        assertNull(r.refused)
        assertEquals(2, r.mixes.size)
        // the straight cut: Spotify's No transition (spotify-mixes.md rule 3)
        assertEquals("""{"v":1,"preset":"none"}""", ForkV2Json.write(r.mixes[1].override.toJson()))
        val ov = r.mixes[0].override
        assertEquals("rCwSRV7P6hY>0X3Y2m9wj5c", r.mixes[0].key)
        assertEquals("X, Y", r.mixes[0].from.artist)
        assertEquals("custom", ov.preset)
        assertEquals(4, ov.bars)
        assertEquals(98.0, ov.gridBpm)
        // seconds-only windows (editor.md §6): A out at 218.142 s, B in at 0
        assertEquals("""{"out":{"sec":218.142},"in":{"sec":0}}""", window(ov))
        assertEquals("overlap", ov.volume)
        // eq knob 0.5 → 0 dB, 0 → the band out (-54 dB), on the measured mapping (editor.md §3 "The bass band"):
        // a slope in 8 steps, as the knob moves in a line, not a line in dB
        val eq = ov.drawing("eq")!!
        assertEquals("beat", eq.unit)
        assertEquals("[[15,-27.093],[16,-54]]", ForkV2Json.write(eq.points("bassDb", true).takeLast(2).map { listOf(it[0], it[1]) }))
        // B's deck keeps the center bass swap's own shape
        assertTrue(eq.points("bassDb", false).isNotEmpty())
        assertEquals(listOf(3), r.skipped.map { it.n })
        assertEquals("no YouTube id for Gone", r.skipped[0].why)
        // the queue: the playlist's tracks in order, a song in no mix too
        assertEquals(listOf("rCwSRV7P6hY", "0X3Y2m9wj5c", "JGwWNGJdvx8"), r.queue!!.map { it.videoId })
        assertEquals("Test", r.name)
        // version 2 has no ids: refused, with why; a newer one too
        assertTrue("no YouTube ids" in ForkV2MixFile.read(export(2)).refused!!)
        assertTrue("newer than this app reads" in ForkV2MixFile.read(export(4)).refused!!)
        // a mix with no bars: drawn in seconds, beat match off; Start bass swap and LP in drawn here
        val r2 = ForkV2MixFile.read(export(3, mix3(to = s1)))
        val o2 = r2.mixes[0].override
        assertEquals("off", o2.beatMatch)
        // no bars: the named lanes (Cut in fade out, Start bass swap, Low pass filter in) drawn in seconds over the mix's own
        // 8 s, so a longer window still ends the mix where Spotify's does (spotify-mixes.md rule 4)
        for (lane in listOf("volume", "eq", "effect")) assertNotNull(o2.drawing(lane), "$lane is drawn, not only named")
        assertEquals("sec", o2.drawing("volume")!!.unit)
        assertEquals("[[0,400],[8,20000]]", ForkV2Json.write(ForkV2MixOverride.presetCurves(o2, 8.0, Double.NaN)!!.`in`["lowpassHz"]!!.map { listOf(it[0], it[1]) }))
        // played over a 12 s window, A is out and B in at the mix's 8 s
        val c12 = ForkV2MixOverride.presetCurves(o2, 12.0, Double.NaN)!!
        assertEquals(0.0, ForkV2EditorGeometry.curveAt(c12.out["gain"]!!, 8.0, false, 0.0), 1e-9)
        assertEquals(1.0, ForkV2EditorGeometry.curveAt(c12.`in`["gain"]!!, 8.0, false, 0.0), 1e-9)
        // Effects style 2 (Reverb cut end) is named: the shape, nothing left out
        assertEquals("reverbCutEnd", o2.fx)
        assertFalse("not carried" in r2.notes.joinToString(" | "), r2.notes.joinToString(" | "))
        // a negative B start (B's 0:00 comes in 1.972 s and 14.486 s after the mix starts): B from 0, that long into the
        // mix (mix-file.md rule 2, B's late entry), no note
        fun late(v: String) = export(3, mix1(",\"toStartMs\":$v"), mix1(",\"toStartMs\":-14486", index = 4, from = s2, to = s3))
        val rl = ForkV2MixFile.read(late("-1972"))
        assertEquals("""{"out":{"sec":218.142},"in":{"sec":0,"delaySec":1.972}}""", window(rl.mixes[0].override))
        assertEquals(0.0, rl.mixes[1].override.`in`!!.sec)
        assertEquals(14.486, rl.mixes[1].override.`in`!!.delaySec)
        assertFalse(rl.notes.any { "late" in it }, rl.notes.joinToString(" | "))
        // an older export's unsigned 2^64 − x can't be read back: B with the mix, and the summary says so
        val wrapped = ForkV2MixFile.read(late("18446744073709549644"))
        assertEquals(0.0, wrapped.mixes[0].override.`in`!!.sec)
        assertEquals(0.0, wrapped.mixes[0].override.`in`!!.delaySec)
        assertTrue("1 mix brings B in late in an older export's unsigned time: here B starts with the mix" in wrapped.notes, wrapped.notes.joinToString(" | "))
    }

    @Test
    fun anUnsetLanePlaysItsBasePresets() {
        val ids = listOf("rCwSRV7P6h", "0X3Y2m9wj5", "JGwWNGJdvx", "ju4KQT0wL0", "G8-3EX34Qv")
        fun mix(i: Int, style: String) =
            """{"index":$i,"from":${t("a$i", "a$i", ids[i] + "A")},"to":${t("b$i", "b$i", ids[i] + "B")},"fromStartMs":100000,"durationMs":16000,"bars":8,"fromBpm":120,"style":{$style}}"""
        val r = ForkV2MixFile.read(
            """{"format":"spotify-mix-export","version":3,"playlist":{"name":"T","tracks":[]},"mixes":[""" + listOf(
                mix(0, "\"basePresetId\":4,\"eq\":4,\"filter\":0"), // Melt: volume unset
                mix(1, "\"basePresetId\":21"), // Surge: all unset, its Effects too
                mix(2, "\"basePresetId\":3,\"volume\":6"), // Rise: eq and filter unset
                mix(3, "\"basePresetId\":19"), // an older preset: its lanes
                mix(4, "\"basePresetId\":99,\"volume\":3"), // an unknown id and an unnamed volume: the default
            ).joinToString(",") + "]}",
        )
        val l = r.mixes.map { ForkV2Json.write(it.override.toJson()["lanes"]) }
        assertTrue(l[0].startsWith("""{"volume":"fadeInFadeOut""""), l[0])
        assertEquals("""{"volume":"fadeInCutOut","eq":"endBassSwap","effect":"hpHalfOut","fx":"reverbOutEnd"}""", l[1])
        assertEquals("""{"volume":"smooth","eq":"endBassSwap","effect":"lpInHpOut"}""", l[2])
        assertEquals("""{"volume":"overlap","eq":"centerBassSwap","effect":"lpBoth"}""", l[3])
        assertEquals("""{"volume":"overlap","eq":"centerBassSwap","effect":"none"}""", l[4])
    }

    /** A curve point short of [x, y] skips its segment; the file still imports (it threw IndexOutOfBounds before). */
    @Test
    fun aMalformedCurvePointSkipsItsSegmentNotTheImport() {
        val bad = """{"index":1,"from":$s1,"to":$s2,"fromStartMs":218142,"durationMs":9919,"bars":4,"fromBpm":98,"style":{"volume":7,"eq":4,"filter":0},""" +
            """"curves":{"eq":{"from":{"low":[{"start":0,"end":0.5,"points":[[0,0.5],[0.5],[0.7,0.2],[1,0.5]]},{"start":0.5,"end":1,"points":[[0,0.5],[]]},""" +
            """{"start":0.5,"end":1,"points":[[0,0.5],[1,0]]}]}}}}"""
        val r = ForkV2MixFile.read(export(3, bad))
        assertNull(r.refused)
        assertEquals(1, r.mixes.size)
        // only the good segment is drawn: 0.5 → 0, i.e. 0 dB at beat 8 down to the band out at beat 16, in 8 steps
        val eq = r.mixes[0].override.drawing("eq")!!
        assertEquals("[[8,0],[9,-1.74],[10,-3.748],[11,-6.124],[12,-9.031],[13,-12.779],[14,-18.062],[15,-27.093],[16,-54]]", ForkV2Json.write(eq.points("bassDb", true).map { listOf(it[0], it[1]) }))
    }

    /** A point or segment bound that isn't a number skips its segment; it was drawn at 0 (NaN through r3). */
    @Test
    fun aNonNumberCurveCoordinateSkipsItsSegment() {
        val bad = """{"index":1,"from":$s1,"to":$s2,"fromStartMs":218142,"durationMs":9919,"bars":4,"fromBpm":98,"style":{"volume":7,"eq":4,"filter":0},""" +
            """"curves":{"eq":{"from":{"low":[{"start":0,"end":0.5,"points":[[null,0.5],[1,0.2]]},{"start":"x","end":1,"points":[[0,0.1],[1,0.1]]},""" +
            """{"start":0,"end":0.5,"points":[[0,0.5],[1,"y"]]},{"start":0.5,"end":1,"points":[[0,0.5],[1,0]]}]}}}}"""
        val r = ForkV2MixFile.read(export(3, bad))
        assertNull(r.refused)
        val eq = r.mixes[0].override.drawing("eq")!!
        assertEquals("[[8,0],[9,-1.74],[10,-3.748],[11,-6.124],[12,-9.031],[13,-12.779],[14,-18.062],[15,-27.093],[16,-54]]", ForkV2Json.write(eq.points("bassDb", true).map { listOf(it[0], it[1]) }))
    }

    /** A segment that is no object is passed over; it ended the whole import before. */
    @Test
    fun aCurveSegmentThatIsNoObjectIsSkipped() {
        val bad = """{"index":1,"from":$s1,"to":$s2,"fromStartMs":218142,"durationMs":9919,"bars":4,"fromBpm":98,"style":{"volume":7,"eq":4,"filter":0},""" +
            """"curves":{"eq":{"from":{"low":[7,null,"x",{"start":0.5,"end":1,"points":[[0,0.5],[1,0]]}]}}}}"""
        val r = ForkV2MixFile.read(export(3, bad))
        assertNull(r.refused)
        val eq = r.mixes[0].override.drawing("eq")!!
        assertEquals("[[8,0],[9,-1.74],[10,-3.748],[11,-6.124],[12,-9.031],[13,-12.779],[14,-18.062],[15,-27.093],[16,-54]]", ForkV2Json.write(eq.points("bassDb", true).map { listOf(it[0], it[1]) }))
    }

    /** A curve of more points than a line holds is thinned and keeps its end, which was cut off. The points are automix.js's. */
    @Test
    fun aCurveOfTooManyPointsKeepsItsEnd() {
        val segments =
            (0 until 20).joinToString(",") { i ->
                fun y(k: Int) = (i * 7 + k * 3) % 11 / 10.0
                """{"start":${i / 20.0},"end":${(i + 1) / 20.0},"points":[[0,${y(0)}],[0.3,${y(1)}],[0.6,${y(2)}],[1,${y(3)}]]}"""
            }
        val long = """{"index":1,"from":$s1,"to":$s2,"fromStartMs":218142,"durationMs":9919,"bars":4,"fromBpm":98,"style":{"volume":7,"eq":4,"filter":0},""" +
            """"curves":{"eq":{"from":{"low":[$segments]}}}}"""
        val points = ForkV2MixFile.read(export(3, long)).mixes[0].override.drawing("eq")!!.points("bassDb", true).map { listOf(it[0], it[1]) }
        assertEquals(128, points.size)
        assertEquals("[[0,-54],[0.09,-19.435],[0.181,-10.404]]", ForkV2Json.write(points.take(3)))
        assertEquals("[[15.57,0.828],[15.774,3.807],[16,6.021]]", ForkV2Json.write(points.takeLast(3)))
        assertEquals(502.751, points.sumOf { it[0] + it[1] }, 1e-6)
    }

    /** The points left are the ones a search through the whole curve each time leaves, and a huge curve is done at once. */
    @Test
    fun thinningIsFastAndLeavesTheSamePoints() {
        fun off(a: List<Double>, p: List<Double>, b: List<Double>) = kotlin.math.abs(p[1] - (if (b[0] > a[0]) a[1] + (b[1] - a[1]) * (p[0] - a[0]) / (b[0] - a[0]) else a[1]))
        for (seed in 1..20) {
            val random = kotlin.random.Random(seed)
            // coarse steps: many points are equally near, and some share an x
            val curve = List(300) { listOf(it / 2 / 10.0, random.nextInt(6) / 5.0) }
            val slow = curve.toMutableList()
            while (slow.size > 128) slow.removeAt((1 until slow.size - 1).minByOrNull { off(slow[it - 1], slow[it], slow[it + 1]) }!!)
            assertEquals(slow, ForkV2SpotifyMix.thinned(curve, 128))
        }
        val random = kotlin.random.Random(7)
        val huge = List(200_000) { listOf(it / 1000.0, random.nextDouble()) }
        val begun = System.nanoTime()
        assertEquals(128, ForkV2SpotifyMix.thinned(huge, 128).size)
        assertTrue((System.nanoTime() - begun) / 1e9 < 10, "took too long")
    }

    /** No durationMs at all is no straight cut: skipped, "its timing is not valid" (rule 7). */
    @Test
    fun aMixWithNoDurationIsSkippedNotACut() {
        val none = """{"index":2,"from":$s2,"to":$s3,"style":{}}"""
        val r = ForkV2MixFile.read(export(3, mix1(), none))
        assertEquals(1, r.mixes.size)
        assertEquals(listOf(2), r.skipped.map { it.n })
        assertEquals("its timing is not valid", r.skipped[0].why)
        // a 1 ms one with no start still is (rule 3)
        assertEquals("""{"v":1,"preset":"none"}""", ForkV2Json.write(ForkV2MixFile.read(export(3, mix1(), mix2)).mixes[1].override.toJson()))
    }

    /** A jogwheel (style or curve) is named in "not carried" (rules 6, 9). */
    @Test
    fun aJogwheelIsNamedNotCarried() {
        fun jog(style: String, curves: String) =
            """{"index":1,"from":$s1,"to":$s2,"fromStartMs":218142,"durationMs":9919,"bars":4,"style":{"volume":7$style},"curves":{$curves}}"""
        val r = ForkV2MixFile.read(export(3, jog(",\"jogwheel\":2", "")))
        assertTrue("not carried: jogwheel" in r.notes, r.notes.joinToString(" | "))
        val rc = ForkV2MixFile.read(export(3, jog("", "\"jogwheel\":{\"from\":[]}")))
        assertTrue("not carried: jogwheel" in rc.notes, rc.notes.joinToString(" | "))
        val r2 = ForkV2MixFile.read(export(3, mix1()))
        assertFalse(r2.notes.any { "jogwheel" in it }, r2.notes.joinToString(" | "))
    }

    /** The same bar on another grid is another second: both are named, or the row would say nothing changed. */
    @Test
    fun theSameBarAtAnotherSecondNamesTheSeconds() {
        fun at(sec: Double) = ForkV2MixOverride.fromJson(ForkV2Json.parse("""{"v":1,"bars":8,"window":{"out":{"bar":40,"beat":2,"sec":$sec}}}"""))
        assertEquals(listOf("mix-out: bar 40.3 (200.5 s) → bar 40.3 (201.25 s)"), ForkV2MixFile.mixChanges(at(200.5), at(201.25)))
        assertEquals(emptyList(), ForkV2MixFile.mixChanges(at(200.5), at(200.5)))
    }

    @Test
    fun aSecondsOnlyPositionReadsAsItsTimeInTheConfirm() {
        val was = ForkV2MixOverride.fromJson(ForkV2Json.parse("""{"v":1,"bars":8,"window":{"out":{"bar":40,"beat":2,"sec":200.5}}}"""))
        val now = ForkV2MixOverride.fromJson(ForkV2Json.parse("""{"v":1,"bars":8,"window":{"out":{"sec":218.142,"nudgeMs":20},"in":{"sec":0}}}"""))
        val lines = ForkV2MixFile.mixChanges(was, now)
        assertTrue("mix-out: bar 40.3 → 218.142 s +20 ms" in lines, lines.joinToString("\n"))
        assertTrue("mix-in: auto → 0 s" in lines, lines.joinToString("\n"))
        assertFalse("undefined" in lines.joinToString("\n") || "null" in lines.joinToString("\n"))
    }
}
