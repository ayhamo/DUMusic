/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import fork.automix.plan.ForkV2Analysis
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class AnalysisStoreTest {
    private val dir = Files.createTempDirectory("store").toFile()

    @AfterTest
    fun clean() {
        dir.deleteRecursively()
    }

    private fun save(version: String) =
        AnalysisStore(dir).put(
            "a",
            ForkV2Analysis().apply {
                analysisVersion = version
                durationSec = 200.0
                loudnessCurve = ForkV2Analysis.Curve().apply { step = 0.1; values = doubleArrayOf(-10.0, -12.0) }
                chromaCurve = ForkV2Analysis.ChromaCurve().apply { step = 0.5; values = arrayOf(DoubleArray(12)); weights = doubleArrayOf(1.0) }
                vocals = mutableListOf(ForkV2Analysis.VocalWindow().apply { fps = 20.0; curve = floatArrayOf(0.5f, 0.25f) })
            },
        )

    @Test
    fun askingWhetherASongIsGoodLeavesItsCurvesToTheOneWhoNeedsThem() {
        save(SongAnalyzer.VERSION)
        val store = AnalysisStore(dir)
        assertTrue(store.isGood("a"))
        val a = assertNotNull(store.get("a"))
        assertEquals(2, a.loudnessCurve?.values?.size)
        assertEquals(1, a.chromaCurve?.values?.size)
        assertEquals(listOf(0.5f, 0.25f), a.vocals.single().curve.toList())
    }

    @Test
    fun anAnalysisOfAnotherVersionGoes() {
        save("simp.0")
        assertFalse(AnalysisStore(dir).isGood("a"))
        assertFalse(File(dir, "a.json.gz").exists())
    }

    @Test
    fun oneWithTheOldSingingStaysToBeSungAgain() {
        save(SongAnalyzer.SINGER_BEFORE)
        val store = AnalysisStore(dir)
        assertFalse(store.isGood("a"))
        assertEquals(1, store.withOldSinging("a")?.vocals?.size)
        assertNull(store.get("a"))
    }

    @Test
    fun aDamagedFileIsNotGood() {
        dir.mkdirs()
        File(dir, "a.json.gz").writeText("nothing")
        assertFalse(AnalysisStore(dir).isGood("a"))
    }
}
