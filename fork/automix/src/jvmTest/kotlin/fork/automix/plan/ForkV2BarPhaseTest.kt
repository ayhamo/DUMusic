/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** analysis-cases.md "The bar" [all], the extension's test_automix_plan.mjs "Bar phase". */
class ForkV2BarPhaseTest {

    private val ib = 0.6

    private fun side(vararg downs: Double) = ForkV2Analysis.BeatSide().apply { downbeats = downs }

    private fun analysis(vararg downs: Double) = ForkV2Analysis().apply {
        bpm = 100.0
        beatIntervalSec = ib
        firstDownbeatSec = 5.999
        durationSec = 200.0
        headBeats = side(*downs)
    }

    @Test
    fun theBarsStartWhereMostModelDownbeatsFallNotAtALoneFirstOne() {
        // SI NO ES CONTIGO's opening as analysed: downbeats 5.999, a pickup at 7.172, then a bar apart from 9.600
        val a = ForkV2BarPhase.apply(analysis(5.999, 7.172, 9.6, 12.0, 14.4, 16.8, 19.2))
        assertTrue(abs(a.firstDownbeatSec - (5.999 + 2 * ib)) < 1e-9, "first downbeat ${a.firstDownbeatSec}")
        val again = a.firstDownbeatSec
        assertEquals(again, ForkV2BarPhase.apply(a).firstDownbeatSec, "phasing again changes nothing")
    }

    @Test
    fun aTieKeepsTheFirstDownbeatsPlace() {
        // places 0, 2, 0, 2
        assertEquals(5.999, ForkV2BarPhase.apply(analysis(6.0, 7.2, 8.4, 9.6)).firstDownbeatSec)
    }

    @Test
    fun theTailGridVotesWithTheTailModelsDownbeatsOnItsOwn() {
        val a = analysis(6.0, 8.4).apply {
            tailGrid = ForkV2Analysis.LocalGrid().apply {
                bpm = 100.0
                beatIntervalSec = ib
                firstDownbeatSec = 150.0
                gridConfidence = 1.0
            }
            tailBeats = side(150.0, 150.6, 153.0, 155.4)
        }
        ForkV2BarPhase.apply(a)
        assertEquals(5.999, a.firstDownbeatSec)
        assertTrue(abs(a.tailGrid!!.firstDownbeatSec - 150.6) < 1e-9, "tail ${a.tailGrid!!.firstDownbeatSec}")
    }

    @Test
    fun anOffGridDownbeatDoesntVoteAndNoDownbeatsChangeNothing() {
        assertEquals(5.999, ForkV2BarPhase.apply(analysis(5.999, 6.9, 7.5, 8.1)).firstDownbeatSec)
        assertEquals(5.999, ForkV2BarPhase.apply(analysis().apply { headBeats = null }).firstDownbeatSec)
    }

    @Test
    fun aSavedAnalysisIsPhasedAsItIsLoaded() {
        val saved = analysis(5.999, 7.172, 9.6, 12.0, 14.4, 16.8, 19.2)
        val text = ForkV2Json.write(saved.toJson())
        val loaded = ForkV2Analysis.fromJsonText(text)
        assertTrue(abs(loaded.firstDownbeatSec - (5.999 + 2 * ib)) < 1e-9, "loaded ${loaded.firstDownbeatSec}")
    }

    /** No Wahala's end as analysed: the tail grid took 0.5025 s (confidence 0.54), the head grid is 0.5714 (0.87). */
    private fun noWahala(tail: DoubleArray) = ForkV2Analysis().apply {
        val iv = 0.5714
        fileKey = "noWahala"
        bpm = 105.0
        beatIntervalSec = iv
        firstDownbeatSec = 1.0
        gridConfidence = 0.87
        durationSec = 209.0
        headBeats = ForkV2Analysis.BeatSide().apply { beats = doubleArrayOf(1.0, 2.0, 3.0); downbeats = doubleArrayOf(1.0) }
        tailBeats = ForkV2Analysis.BeatSide().apply { beats = tail; downbeats = doubleArrayOf(150 + 4 * iv) }
        tailGrid = ForkV2Analysis.LocalGrid().apply {
            bpm = 119.4
            beatIntervalSec = 0.5025
            firstDownbeatSec = 150 + 4 * iv
            gridConfidence = 0.54
        }
    }

    private fun noWahalaBeats(): DoubleArray {
        val iv = 0.5714
        val list = ArrayList<Double>()
        var k = 0
        while (150 + k * iv < 208) {
            list.add(150 + k * iv)
            if (k % 2 == 1) list.add(150 + k * iv + 0.08)
            k++
        }
        return list.toDoubleArray()
    }

    /** analysis-cases.md "A weak grid at the other end's tempo" (the extension's test, the phone's BarPhaseTest). */
    @Test
    fun aWeakGridIsFittedAtTheOtherEndsTempo() {
        val iv = 0.5714
        val beats = noWahalaBeats()
        val p = ForkV2BarPhase.apply(noWahala(beats))
        val t = p.tailGrid!!
        assertTrue(abs(t.beatIntervalSec - iv) < 0.0005, "tail beat ${t.beatIntervalSec}")
        assertTrue(t.gridConfidence >= 0.95, "confidence ${t.gridConfidence}")
        assertTrue(abs(t.firstDownbeatSec - (150 + 4 * iv)) < 0.02, "bar ${t.firstDownbeatSec}")
        assertEquals(iv, p.beatIntervalSec, "the strong head grid stays")
        val before = doubleArrayOf(t.bpm, t.beatIntervalSec, t.firstDownbeatSec, t.gridConfidence, p.firstDownbeatSec)
        ForkV2BarPhase.apply(p)
        val again = p.tailGrid!!
        assertTrue(before.contentEquals(doubleArrayOf(again.bpm, again.beatIntervalSec, again.firstDownbeatSec, again.gridConfidence, p.firstDownbeatSec)), "a second pass changes nothing")

        // beats that don't sit on the head's tempo either: the weak grid stays weak
        val loose = DoubleArray(beats.size) { beats[it] + (it % 3) * 0.13 }
        val b = noWahala(loose).apply { tailBeats!!.downbeats = doubleArrayOf(loose[0]) }
        assertEquals(0.5025, ForkV2BarPhase.apply(b).tailGrid!!.beatIntervalSec)

        // Apple's grids are Apple's; both weak, or no model beats at one end: unchanged
        assertEquals(0.5025, ForkV2BarPhase.apply(noWahala(beats).apply { analysisVersion = "simp.1+apple3" }).tailGrid!!.beatIntervalSec)
        assertEquals(0.5025, ForkV2BarPhase.apply(noWahala(beats).apply { gridConfidence = 0.5 }).tailGrid!!.beatIntervalSec)
        assertEquals(0.5025, ForkV2BarPhase.apply(noWahala(beats).apply { headBeats = null }).tailGrid!!.beatIntervalSec)
    }

    @Test
    fun aWeakHeadGridIsFittedAtTheTailsTempoAndASavedAnalysisIsRefittedOnLoad() {
        // the same end, mirrored: the weak grid is the head's, the tail's is strong
        val iv = 0.5714
        val beats = noWahalaBeats().map { it - 149.0 }.toDoubleArray()
        val a = ForkV2Analysis().apply {
            bpm = 119.4
            beatIntervalSec = 0.5025
            firstDownbeatSec = 1 + 4 * iv
            gridConfidence = 0.54
            durationSec = 209.0
            headBeats = ForkV2Analysis.BeatSide().apply { this.beats = beats; downbeats = doubleArrayOf(1 + 4 * iv) }
            tailBeats = ForkV2Analysis.BeatSide().apply { this.beats = doubleArrayOf(150.0, 151.0); downbeats = doubleArrayOf(150.0) }
            tailGrid = ForkV2Analysis.LocalGrid().apply { bpm = 105.0; beatIntervalSec = iv; firstDownbeatSec = 150.0; gridConfidence = 0.87 }
        }
        // saved before the rule, loaded after it (the extension's withBarPhase on load)
        val loaded = ForkV2Analysis.fromJsonText(ForkV2Json.write(a.toJson()))
        assertTrue(abs(loaded.beatIntervalSec - iv) < 0.0005, "head beat ${loaded.beatIntervalSec}")
        assertTrue(abs(loaded.bpm - 60 / loaded.beatIntervalSec) < 1e-9)
        assertTrue(loaded.gridConfidence >= 0.95, "confidence ${loaded.gridConfidence}")
        assertEquals(iv, loaded.tailGrid!!.beatIntervalSec, "the strong tail grid stays")
    }

    @Test
    fun aHeaderTellsWhatASavedAnalysisIsWithoutItsCurves() {
        fun curve() = ForkV2Analysis.Curve().apply { step = 0.1; values = doubleArrayOf(-10.0, Double.NaN, -12.5) }
        val a = analysis(5.999, 7.172, 9.6, 12.0, 14.4, 16.8, 19.2).apply {
            fileKey = "a song with [ and ] in it"
            analysisVersion = "simp.2"
            energyCurve = doubleArrayOf(0.5, 1.0)
            chroma = DoubleArray(12) { 0.5 }
            chromaCurve = ForkV2Analysis.ChromaCurve().apply { step = 0.5; values = arrayOf(DoubleArray(12), null); weights = doubleArrayOf(1.0, 0.0) }
            loudnessCurve = curve()
            bassCurve = curve()
            vocals = mutableListOf(ForkV2Analysis.VocalWindow().apply { startSec = 2.0; fps = 20.0; this.curve = floatArrayOf(0.1f, 0.9f) })
        }
        for (end in listOf(null, ForkV2Analysis.LocalGrid().apply { bpm = 100.0; beatIntervalSec = ib; firstDownbeatSec = 150.0; gridConfidence = 1.0 })) {
            a.tailGrid = end
            val text = ForkV2Json.write(a.toJson())
            val whole = ForkV2Analysis.fromJsonText(text)
            val header = ForkV2Analysis.headerFromJsonText(text)
            for (read in listOf(whole, header)) {
                assertEquals(a.fileKey, read.fileKey)
                assertEquals(a.analysisVersion, read.analysisVersion)
                assertEquals(a.durationSec, read.durationSec)
                assertEquals(true, read.tailGridKnown)
                assertEquals(end == null, read.tailGrid == null)
                assertTrue(read.headBeats != null && read.tailBeats == null)
                assertEquals(listOf(2.0 to 20.0), read.vocals.map { it.startSec to it.fps })
            }
            assertEquals(3, whole.loudnessCurve!!.values.size)
            assertEquals(2, whole.chromaCurve!!.values.size)
            assertEquals(2, whole.vocals.single().curve.size)
            assertTrue(header.loudnessCurve == null && header.chromaCurve == null && header.chroma == null && header.vocals.single().curve.isEmpty())
        }
    }
}
