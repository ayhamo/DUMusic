/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.Assume

class ForkV2BestSpotTest {
    /** 120 BPM from 0.4 s, 200 s long, 40 s of intro, bass and singing where asked. */
    private fun song(bass: ((Double) -> Boolean)? = { true }, key: String = "C major", sung: (Int) -> Boolean = { false }) = ForkV2Analysis().apply {
        bpm = 120.0
        beatIntervalSec = 0.5
        firstDownbeatSec = 0.4
        gridConfidence = 1.0
        durationSec = 200.0
        energyCurve = DoubleArray(25) { 1.0 }
        energy = 1.0
        introEndSec = 24.0
        outroStartSec = 180.0
        tailGridKnown = false
        keyName = key
        keyConfidence = 0.9
        vocals.add(ForkV2Analysis.VocalWindow().also { it.startSec = 0.0; it.fps = 1.0; it.curve = FloatArray(200) { t -> if (sung(t)) 1f else 0f } })
        if (bass != null) {
            fun curve(value: (Double) -> Double) = mapOf("start" to 0.0, "step" to 0.1, "values" to List(2000) { value(it / 10.0) })
            val curves = ForkV2Analysis.fromJson(mapOf("bassCurve" to curve { if (bass(it)) 1.0 else 0.0 }, "loudnessCurve" to curve { -10.0 }))
            bassCurve = curves.bassCurve
            loudnessCurve = curves.loudnessCurve
        }
    }

    private fun plan(a: ForkV2Analysis, b: ForkV2Analysis, ov: String? = null, bars: Int = 0, pos: Double = 20.0): ForkV2Planner.Plan {
        ForkV2Moves.clear()
        return ForkV2Planner.plan(ForkV2Automix.settings(bars), "a", "b", a, b, 200.0, pos, pos + 4.5, null, ov?.let { ForkV2MixOverride.fromJson(ForkV2Json.parse(it)) })
    }

    private fun ForkV2Planner.Plan.plain() = style == "blend" && shape == null

    @Test
    fun `the blend moves off a stretch where neither song has bass`() {
        val usual = plan(song(), song())
        val p = plan(song({ it < 175 }), song())
        assertTrue(usual.plain() && p.plain(), "$usual / $p")
        assertTrue(p.mixOutTrackTime + p.durationSec / 2 <= 177.1, "$p")
    }

    @Test
    fun `the next song's first lines are not skipped`() {
        val usual = plan(song(), song())
        val p = plan(song(), song(sung = { it < 8 }))
        assertTrue(usual.plain() && usual.mixInTrackTime > 8, "$usual")
        assertTrue(p.plain() && p.mixInTrackTime < 1, "$p")
    }

    @Test
    fun `two songs that sing all through get the ladder and never a blend`() {
        val p = plan(song(sung = { true }), song(sung = { true }))
        assertTrue(!p.plain(), "$p")
    }

    @Test
    fun `songs without curves get a plain blend of 4 bars at the end`() {
        val p = plan(song(null), song())
        assertTrue(p.plain() && p.bars == 4, "$p")
        assertTrue(p.mixOutTrackTime > 185, "$p")
    }

    @Test
    fun `clashing keys get a shorter blend`() {
        assertEquals(8, plan(song(), song()).bars)
        assertEquals(4, plan(song(), song(key = "F# major")).bars)
    }

    @Test
    fun `keys two steps apart on the circle of fifths are apart when both are trusted`() {
        fun apart(a: String, b: String, trust: Double = 0.9) = ForkV2Planner.keysApart(song(key = a), song(key = b).apply { keyConfidence = trust })
        for ((a, b) in listOf("D minor" to "A major", "C major" to "D major", "C major" to "F# major")) assertTrue(apart(a, b) && apart(b, a), "$a, $b")
        for ((a, b) in listOf("F major" to "A minor", "C major" to "C major", "A minor" to "C major", "C major" to "")) assertFalse(apart(a, b), "$a, $b")
        assertFalse(apart("C major", "F# major", trust = 0.2))
    }

    /** Both songs at full strength all through: 8 bars cost more than they are worth, though these keys don't clash. */
    @Test
    fun `keys apart make the blend shorter and Auto never takes 16 bars`() {
        assertEquals(8, plan(song(), song()).bars)
        val p = plan(song(), song(key = "D major"))
        assertFalse(ForkV2Planner.harmonicEvidence(song(), song(key = "D major")).shortBlend)
        assertEquals(4, p.bars, "$p")
    }

    @Test
    fun `a searched blend starts in the last 30 percent of the song`() {
        val a = song().apply { durationSec = 100.0; outroStartSec = 80.0 }
        fun short(bars: Int) = ForkV2Planner.plan(ForkV2Automix.settings(bars), "a", "b", a, song(), 100.0, 0.0, 4.5, null, null)
        for (p in listOf(plan(song(), song()), plan(song({ it < 165 }), song()))) assertTrue(p.plain() && p.mixOutTrackTime >= 140, "$p")
        val free = short(0)
        assertTrue(free.plain() && free.mixOutTrackTime >= 70, "$free")
        // 16 bars can't start that late: as late as they fit
        val set = short(16)
        assertTrue(set.plain() && set.bars == 16 && set.mixOutTrackTime in 64.0..70.0, "$set")
    }

    @Test
    fun `a length the user set is searched at that length and a placed mix is not moved`() {
        assertEquals(16, plan(song(), song(), bars = 16).bars)
        assertEquals(4, plan(song(), song(), """{"v":1,"bars":4}""").bars)
        assertEquals(170.4, plan(song({ it < 165 }), song(), """{"v":1,"bars":8,"window":{"out":{"sec":170.4}}}""").mixOutTrackTime, 0.01)
    }

    /** automix.js: the pair's length, then the setting's, and only then the short one for clashing keys. */
    @Test
    fun `a length asked for beats clashing keys`() {
        val b = song(key = "F# major")
        assertEquals(4, plan(song(), b).bars)
        assertEquals(16, plan(song(), b, """{"v":1,"preset":"blend"}""", bars = 16).bars)
        assertEquals(16, plan(song(), b, """{"v":1,"preset":"blend","bars":16}""", bars = 8).bars)
        assertEquals(16, plan(song(null), b, """{"v":1,"preset":"blend","bars":16}""").bars, "without a search")
    }

    /** Only a saved mix-in goes further than a quarter into the next song. */
    @Test
    fun `a saved mix-out alone keeps the mix-in in the first quarter`() {
        val late = song().apply { introEndSec = 120.0 }
        val capped = plan(song(), late, """{"v":1,"bars":8,"window":{"out":{"sec":170.4}}}""")
        assertEquals(170.4, capped.mixOutTrackTime, 0.01)
        assertTrue(capped.mixInTrackTime in 46.0..50.0, "$capped")
        assertEquals(104.4, plan(song(), late, """{"v":1,"bars":8,"window":{"out":{"sec":170.4},"in":{"sec":104.4}}}""").mixInTrackTime, 0.01)
    }

    /** The lyrics have the song's times, not the video's. */
    @Test
    fun `a music video's lyrics don't count in a blend`() {
        fun plan(video: Boolean, lyrics: Boolean): String {
            ForkV2Moves.clear()
            val a = song().apply { fileKey = "a"; musicVideo = video; vocals.clear() } // only the lyrics tell where it is sung
            val sung = ForkV2Planner.Sung().also { if (lyrics) it.out = arrayOf(doubleArrayOf(150.0, 199.0)) else it.out = null }
            val b = song(sung = { true }).apply { fileKey = "b" }
            return ForkV2Planner.plan(ForkV2Automix.settings(0), "a", "b", a, b, 200.0, 20.0, 24.5, sung, null).toString()
        }
        assertEquals(plan(video = true, lyrics = false), plan(video = true, lyrics = true))
        assertNotEquals(plan(video = false, lyrics = false), plan(video = false, lyrics = true))
    }

    /** A preset picked without a window goes where the search puts it; a mix the user drew stays at the natural end. */
    @Test
    fun `a picked preset is searched and a drawn mix is not`() {
        val a = song({ it < 175 })
        val picked = plan(a, song(), """{"v":1,"preset":"blend"}""")
        val searches = ForkV2BestSpot.searches
        val drawn = plan(a, song(), """{"v":1,"preset":"custom","lanes":{"volume":"crossfade","eq":"none","effect":"none"}}""")
        assertEquals(searches, ForkV2BestSpot.searches)
        assertEquals("blend", picked.preset)
        assertTrue(picked.mixOutTrackTime < drawn.mixOutTrackTime, "$picked / $drawn")
    }

    @Test
    fun `a pair is scored once and a passed spot gives way to a later one`() {
        val a = song()
        val b = song()
        val first = plan(a, b)
        val searches = ForkV2BestSpot.searches
        assertEquals(first.toString(), plan(a, b, pos = 21.0).toString())
        val late = plan(a, b, pos = first.mixOutTrackTime)
        assertEquals(searches, ForkV2BestSpot.searches)
        assertNotEquals(first.mixOutTrackTime, late.mixOutTrackTime)
        assertTrue(late.mixOutTrackTime >= first.mixOutTrackTime + 4.5, "$late")
    }

    @Test
    fun `a long blend never runs past a short next song's end`() {
        // the next song sings its first 12 s, so its later entries are the clean ones
        val short = song(sung = { it < 12 }).apply { durationSec = 72.0; outroStartSec = 66.0 }
        val p = plan(song(sung = { true }), short, """{"v":1,"preset":"blend","bars":32}""")
        assertTrue(p.mixInTrackTime + 64 * p.rate <= 72, "$p")
    }

    /** A window placed without a length plays at the fallback's: here 4 bars instead of 8 (editor.md §6). */
    @Test
    @Suppress("UNCHECKED_CAST")
    fun `a nudge of a blend on Auto keeps its length`() {
        val file = File(rulebookDir(), "automix/blend-cases.json")
        Assume.assumeTrue("an older rulebook", file.isFile)
        val all = ForkV2Json.parse(file.readText()) as Map<String, Any?>
        fun songOf(id: String) = ForkV2Analysis.fromJson((all["analyses"] as Map<String, Any?>).getValue(id) as Map<String, Any?>)
        val (from, to) = "qPRNIHxLhmc" to "r7zTKRonHXM"
        val (a, b) = songOf(from) to songOf(to)
        fun planOf(ov: ForkV2MixOverride?): ForkV2Planner.Plan {
            ForkV2Moves.clear()
            return ForkV2Planner.plan(ForkV2Automix.settings(), from, to, a, b, a.durationSec, (all["pos"] as Number).toDouble(), (all["earliest"] as Number).toDouble(), null, ov)
        }
        val auto = planOf(null)
        fun edit(was: ForkV2MixOverride?, e: ForkV2Cues.Edit, p: ForkV2Planner.Plan = auto, change: ForkV2MixOverride.() -> Unit) =
            ForkV2EditorGeometry.edited(was, e.preset) { change(); ForkV2Cues.edited(was, this, e, p, ForkV2EditorGeometry.editorGrid(a, true), ForkV2EditorGeometry.editorGrid(b, false)) }
        fun ForkV2MixOverride.nudge() {
            out = ForkV2EditorGeometry.positionOf(auto.mixOutTrackTime + 0.01, ForkV2EditorGeometry.editorGrid(a, true), false, false)
            `in` = ForkV2EditorGeometry.positionOf(auto.mixInTrackTime, ForkV2EditorGeometry.editorGrid(b, false), false, false)
        }
        val window = ForkV2Cues.Edit(window = true)
        assertEquals(8 to 4, auto.bars to planOf(ForkV2MixOverride().also { it.nudge() }).bars)
        val kept = planOf(edit(null, window) { nudge() })
        assertEquals(8, kept.bars)
        assertEquals(0.01, kept.mixOutTrackTime - auto.mixOutTrackTime, 0.002)
        val four = ForkV2MixOverride.fromJson(ForkV2Json.parse("""{"v":1,"bars":4}"""))
        assertEquals(4, edit(four, window) { nudge() }!!.bars, "a length picked stays")
        assertEquals(0, edit(null, window, auto.copy().also { it.shape = "dropin" }) { nudge() }!!.bars, "only a plain blend")
        assertEquals(0, edit(null, ForkV2Cues.Edit(beatMatch = true)) { beatMatch = "off" }!!.bars, "another edit")
    }

    /** The rulebook's cases, planned from real songs. */
    @Test
    @Suppress("UNCHECKED_CAST")
    fun `the shared cases`() {
        val file = File(rulebookDir(), "automix/blend-cases.json")
        Assume.assumeTrue("an older rulebook", file.isFile)
        val all = ForkV2Json.parse(file.readText()) as Map<String, Any?>
        val songs = (all["analyses"] as Map<String, Any?>).mapValues { ForkV2Analysis.fromJson(it.value as Map<String, Any?>) }
        val cases = all["cases"] as List<Map<String, Any?>>
        val wrong =
            cases.mapNotNull { c ->
                ForkV2Moves.clear()
                val from = c["from"] as String
                val to = c["to"] as String
                val a = songs.getValue(from)
                val p = ForkV2Planner.plan(ForkV2Automix.settings(), from, to, a, songs.getValue(to), a.durationSec, (all["pos"] as Number).toDouble(), (all["earliest"] as Number).toDouble(), null, null)
                val want = c["plan"] as Map<String, Any?>
                fun off(key: String, got: Double) = abs((want[key] as Number).toDouble() - got)
                val right = ForkV2Moves.moveOf(p) == want["kind"] && off("bars", p.bars.toDouble()) == 0.0 && off("mixOut", p.mixOutTrackTime) <= 0.05 &&
                    off("mixIn", p.mixInTrackTime) <= 0.05 && off("durationSec", p.durationSec) <= 0.05 && (p.tools?.moves ?: emptyList<String>()) == want["tools"]
                if (right) null else "$from > $to: $p, not $want"
            }
        assertTrue(cases.size >= 26 && wrong.isEmpty(), wrong.joinToString("\n"))
    }
}
