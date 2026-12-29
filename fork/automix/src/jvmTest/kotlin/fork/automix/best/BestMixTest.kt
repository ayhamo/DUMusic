/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.best

import fork.automix.mix.ClickSong
import fork.automix.plan.ForkV2Automix
import fork.automix.plan.ForkV2Json
import fork.automix.plan.ForkV2KickLock
import fork.automix.plan.rulebookDir
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/** The rulebook's best-mix-cases.json. */
class BestMixTest {
    private val cases: Map<*, *> by lazy {
        ForkV2Json.parse(File(rulebookDir(), "automix/best-mix-cases.json").readText()) as Map<*, *>
    }

    private fun rows(name: String) = (cases[name] as List<*>).map { it as Map<*, *> }

    private fun key(m: Any?) = (m as? Map<*, *>)?.let { CamelotKey((it["num"] as Number).toInt(), (it["letter"] as String)[0]) }

    private fun edge(m: Any?): EdgeSummary {
        val e = m as Map<*, *>
        fun n(k: String) = (e[k] as? Number)?.toDouble()
        return EdgeSummary(n("bpm"), key(e["key"]), n("subBass"), n("loudness"), n("energy"), n("vocal"))
    }

    private fun song(m: Any?, plannable: Boolean) =
        (m as? Map<*, *>)?.let { s ->
            val sum = (s["summary"] as? Map<*, *>)?.let { SongSummary(edge(it["head"]), edge(it["tail"])) }
            BestMix.Song(s["key"] as String, sum, plannable && sum != null)
        }

    @Test
    fun guesses() {
        for (c in rows("predict")) assertEquals((c["cost"] as Number).toDouble(), PairCost.of(edge(c["tail"]), edge(c["head"])).total, 1e-6, "${c["name"]}")
        for (c in cases["harmony"] as List<*>) (c as List<*>).let { (x, y, h) -> assertEquals((h as Number).toDouble(), PairCost.harmony(key(x)!!, key(y)!!), "$x $y") }
    }

    @Test
    fun differentSubBassStillMixesOnTheBeat() {
        fun cost(subBass: Double, bpm: Double) = PairCost.of(EdgeSummary(bpm = 120.0, subBass = 0.0), EdgeSummary(bpm = bpm, subBass = subBass)).kind
        assertEquals(PairCost.ON_THE_BEAT, cost(0.95, 121.0))
        assertEquals(PairCost.PLAY_OUT, cost(0.95, 150.0))
    }

    @Test
    fun aPairIsComparedWithoutItsKicks() {
        var asked = 0
        var locked = 0
        val songs = listOf(120.0, 124.0, 128.0, 94.0).mapIndexed { i, bpm -> ClickSong(bpm, 48_000, i % 2, 0.21 + i * 0.05).analysis("s$i") }
        ForkV2Automix.kickLock = { _, _, _, _ ->
            asked++
            ForkV2KickLock.Result().apply { shift = -0.03 }
        }
        try {
            for ((i, from) in songs.withIndex()) for ((j, to) in songs.withIndex()) {
                if (i == j) continue
                val p = ForkV2Automix.planShown("s$i", "s$j", from, to, from.durationSec, pos = 30.0, history = false).plan
                locked += asked
                asked = 0
                val compared = ForkV2Automix.planCompared("s$i", "s$j", from, to, pos = 30.0)
                BestMix.planCost("s$i", "s$j", from, to)
                assertEquals(0, asked)
                assertEquals(
                    listOf(p.style, p.shape, p.fallback, p.handoff, p.bridge, p.warnings.orEmpty().toList()),
                    listOf(compared.style, compared.shape, compared.fallback, compared.handoff, compared.bridge, compared.warnings.orEmpty().toList()),
                    "$i > $j",
                )
            }
            assertTrue(locked > 0, "no pair here has kicks to leave out")
        } finally {
            ForkV2Automix.kickLock = null
        }
    }

    @Test
    fun paths() {
        for (c in rows("optimize")) {
            val start = (c["start"] as List<*>).map { (it as Number).toDouble() }.toDoubleArray()
            val pair = (c["pair"] as List<*>).map { r -> (r as List<*>).map { (it as? Number)?.toDouble() ?: Double.POSITIVE_INFINITY }.toDoubleArray() }.toTypedArray()
            assertEquals((c["order"] as List<*>).map { (it as Number).toInt() }, Path.shortest(start, pair), "${c["name"]}")
        }
    }

    @Test
    fun orders() {
        for (c in rows("sort")) {
            val plans = c["plans"] as? Map<*, *>
            val songs = (c["songs"] as List<*>).map { song(it, plans != null)!! }
            // a pair the case doesn't list can't be planned
            val got = BestMix.sort(songs, song(c["before"], plans != null), plans?.let { p -> { a, b -> (p["$a>$b"] as? Number)?.toDouble() ?: Double.NaN } })
            if (c["refused"] != null) assertNull(got, "${c["name"]}")
            else assertEquals(c["order"], got!!.order.map { songs[it].id }, "${c["name"]}")
            (c["planned"] as? Number)?.let { assertEquals(it.toInt(), got!!.planned, "${c["name"]}") }
        }
    }
}
