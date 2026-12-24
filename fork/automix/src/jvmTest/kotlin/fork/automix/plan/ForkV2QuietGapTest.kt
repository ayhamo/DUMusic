/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Assume

class ForkV2QuietGapTest {
    /** 120 BPM from 0.4 s, 200 s long, bass where [bass] says so. */
    private fun song(bass: ((Double) -> Boolean)?) = ForkV2Analysis().apply {
        bpm = 120.0
        beatIntervalSec = 0.5
        firstDownbeatSec = 0.4
        gridConfidence = 1.0
        durationSec = 200.0
        energyCurve = DoubleArray(ceil(200 / 8.0).toInt()) { 1.0 }
        energy = 1.0
        introEndSec = 40.0
        outroStartSec = 180.0
        tailGridKnown = false
        keyName = "C major"
        keyConfidence = 0.9
        vocals.add(ForkV2Analysis.VocalWindow().also { it.startSec = 0.0; it.fps = 1.0; it.curve = FloatArray(200) })
        if (bass != null) bassCurve = ForkV2Analysis.fromJson(mapOf("bassCurve" to mapOf("start" to 0.0, "step" to 0.25, "values" to List(800) { if (bass(it / 4.0)) 1.0 else 0.0 }))).bassCurve
    }

    private fun plan(a: ForkV2Analysis, b: ForkV2Analysis, ov: String? = null, bars: Int = 0) =
        ForkV2Planner.planAuto(ForkV2Automix.settings(bars), "a", "b", a, b, 200.0, 20.0, 24.5, null, ov?.let { ForkV2MixOverride.fromJson(ForkV2Json.parse(it)) })

    private val stopsEarly = song { it < 165 }
    private val startsLate = song { it > 48 }

    @Test
    fun `a mix with no bass from either song moves until the gap is at most half as long`() {
        val was = plan(song(null), song(null))
        val gap = ForkV2QuietGap.heard(was, stopsEarly, startsLate)
        assertTrue(gap >= 4, "$gap s")
        val p = plan(stopsEarly, startsLate)
        assertNotNull(p.quietGap, "$p")
        assertTrue(ForkV2QuietGap.heard(p, stopsEarly, startsLate) <= gap / 2, "$p")
        assertTrue(p.mixOutTrackTime <= was.mixOutTrackTime && p.mixInTrackTime <= 50)
    }

    @Test
    fun `a mix with bass all through stays`() {
        val p = plan(song { true }, song { true })
        assertNull(p.quietGap)
        assertEquals(plan(song(null), song(null)).toString(), p.toString())
    }

    @Test
    fun `without the bass of one song nothing moves`() {
        assertNull(plan(stopsEarly, song(null)).quietGap)
        assertNull(plan(song(null), startsLate).quietGap)
    }

    @Test
    fun `what the user picked stays`() {
        for (ov in listOf("""{"v":1,"bars":8}""", """{"v":1,"preset":"blend"}""", """{"v":1,"bars":8,"window":{"out":{"sec":170}}}"""))
            assertNull(plan(stopsEarly, startsLate, ov).quietGap, ov)
        assertNull(plan(stopsEarly, startsLate, bars = 16).quietGap)
    }

    /** The rulebook's cases, measured on real songs: 14 that move and 8 that stay. */
    @Test
    @Suppress("UNCHECKED_CAST")
    fun `the shared cases`() {
        val file = File(rulebookDir(), "automix/quiet-gap-cases.json")
        Assume.assumeTrue("an older rulebook", file.isFile)
        val all = ForkV2Json.parse(file.readText()) as Map<String, Any?>
        val songs = (all["analyses"] as Map<String, Any?>).mapValues { ForkV2Analysis.fromJson(it.value as Map<String, Any?>) }
        val wrong = ArrayList<String>()
        val cases = all["cases"] as List<Map<String, Any?>>
        for (c in cases) {
            val from = c["from"] as String
            val to = c["to"] as String
            val a = songs.getValue(from)
            val b = songs.getValue(to)
            val p = ForkV2Planner.planAuto(ForkV2Automix.settings(), from, to, a, b, a.durationSec, (all["pos"] as Number).toDouble(), (all["earliest"] as Number).toDouble(), null, null)
            var want = c["after"] as Map<String, Any?>
            // the extension rolls this one into the next song's drop, which moves its entry 3 bars back; the apps have no such roll
            if (from == "XsMvL1uvl_o") want = want + ("mixIn" to 20.31)
            fun off(key: String, got: Double) = abs((want[key] as Number).toDouble() - got)
            val right = off("mixOut", p.mixOutTrackTime) <= 0.05 && off("mixIn", p.mixInTrackTime) <= 0.05 && off("durationSec", p.durationSec) <= 0.05 &&
                off("bars", p.bars.toDouble()) == 0.0 && p.shape == want["shape"] && p.quietGap?.was == (if (c["moved"] == true) (c["gapBefore"] as Number).toDouble() else null) &&
                abs(ForkV2QuietGap.heard(p, a, b) - (c["gapAfter"] as Number).toDouble()) < 1e-9
            if (!right) wrong += "$from > $to: $p, gap ${ForkV2QuietGap.heard(p, a, b)}, not $want, gap ${c["gapAfter"]}"
        }
        assertEquals(22, cases.size)
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
    }
}
