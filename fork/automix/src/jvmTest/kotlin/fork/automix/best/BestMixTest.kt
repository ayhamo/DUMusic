/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
 */
package fork.automix.best

import fork.automix.plan.ForkV2Json
import fork.automix.plan.rulebookDir
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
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
