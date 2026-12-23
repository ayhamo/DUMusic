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
package fork.analysis

import fork.automix.plan.ForkV2Analysis
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.assertTrue
import org.junit.Test

/** How far the found beats are from the true ones, on songs made up with a known tempo. */
class BeatAccuracyTest {
    private class Result(val song: MadeSong, val found: ForkV2Analysis) {
        private val beats = (found.headBeats!!.beats + found.tailBeats!!.beats).toList().distinct()
        val truth = song.beats.map { it.at }.filter { t -> t <= SongAnalyzer.BEATS_SEC || t >= song.sec - SongAnalyzer.BEATS_SEC }

        /** Found minus true, in ms, for each true beat's nearest. */
        val offMs = truth.map { t -> (beats.minBy { abs(it - t) } - t) * 1000 }
        val share = offMs.count { abs(it) <= 25 }.toDouble() / offMs.size
        val near = offMs.filter { abs(it) <= 25 }

        /** The steady grid's worst error over the stretch it was measured on, in ms. */
        fun gridOffMs(): Double {
            val to = minOf(song.sec, SongAnalyzer.BEATS_SEC)
            return song.beats.filter { it.at <= to }.maxOf { b ->
                val k = ((b.at - found.firstDownbeatSec) / found.beatIntervalSec).roundToInt()
                abs(found.firstDownbeatSec + k * found.beatIntervalSec - b.at) * 1000
            }
        }
    }

    private fun measure(name: String, song: MadeSong, rate: Int = 44_100): Result {
        val a = loadModels().use { SongAnalyzer(it.beats, it.vocals).analyse(name, Tape(song.render(rate), rate)) }
        val r = Result(song, a)
        println(
            "BEATS %-24s %.3f BPM, beats found %.0f%%, off by %.1f ms on average (bias %+.1f, worst %.1f), grid worst %.1f ms, confidence %.2f".format(
                name, a.bpm, r.share * 100, r.near.map(::abs).average(), r.near.average(), r.near.maxOf(::abs), r.gridOffMs(), a.gridConfidence,
            ),
        )
        return r
    }

    @Test
    fun rulebookSongs() {
        val rules = rulebook("analysis-cases.json")
        for (case in rules.rows("synthetic")) {
            val checks = case["check"] as List<*>
            val missed = (case["knownMiss"] as? Map<*, *>)?.keys.orEmpty()
            if ("beats" !in checks && "downbeat" !in checks) continue
            val r = measure(case["name"] as String, MadeSong.of(case["song"] as Map<*, *>))
            if ("beats" in checks) assertTrue(r.share >= 0.95, "${case["name"]}: ${r.share} of the beats")
            if ("tempo" in checks) assertTrue(abs(r.found.bpm - r.song.beats[0].bpm) <= 0.5, "${case["name"]}: ${r.found.bpm} BPM")
            if ("downbeat" in checks && "downbeat" !in missed) {
                val bars = r.song.beats.filter { it.inBar == 0 }.map { it.at }
                // every fourth found beat from the model's first bar on; our bar vote comes after this rule
                val beats = r.found.headBeats!!.beats
                val first = beats.indices.minBy { abs(beats[it] - r.found.headBeats!!.downbeats[0]) }
                val found = beats.filterIndexed { i, _ -> (i - first) % 4 == 0 }
                val share = bars.count { b -> found.any { abs(it - b) <= 0.025 } }.toDouble() / bars.size
                assertTrue(share >= 0.9, "${case["name"]}: $share of the bars")
            }
        }
    }

    /**
     * Whole songs at awkward tempos and at a hi-res copy's and a video's rate: the grid must hold at both ends.
     * The model places this kit's beats 7 to 17 ms late, by the tempo (its own Python front end too, 7 to 13 ms), so the
     * spread around that is checked (one of the model's frames is 20 ms), and the lateness on its own.
     */
    @Test
    fun wholeSongs() {
        for ((bpm, rate) in listOf(97.3 to 48_000, 123.45 to 44_100, 140.2 to 96_000)) {
            val song = MadeSong(200.0, "drums", listOf(MadeSong.Part(0.73, bpm)))
            val r = measure("drums-$bpm at $rate Hz", song, rate)
            val late = r.offMs.sorted()[r.offMs.size / 2]
            println("SPREAD $bpm: ${r.offMs.map { abs(it - late) }.average()} ms around $late ms")
            assertTrue(abs(late) < 20, "$late ms late")
            assertTrue(r.offMs.count { abs(it - late) <= 20 } >= 0.97 * r.offMs.size)
            assertTrue(abs(r.found.bpm - bpm) < 0.05, "opening ${r.found.bpm}")
            assertTrue(abs(r.found.tailGrid!!.bpm - bpm) < 0.05, "end ${r.found.tailGrid!!.bpm}")
            assertTrue(r.gridOffMs() < 25, "grid ${r.gridOffMs()} ms off")
            val bars = song.beats.filter { it.inBar == 0 }.map { it.at }
            for (first in listOf(r.found.firstDownbeatSec, r.found.tailGrid!!.firstDownbeatSec)) assertTrue(bars.any { abs(it - first) < 0.025 }, "bar at $first")
        }
    }

    @Test
    fun aVoiceIsHeardWhereItIs() {
        val case = rulebook("analysis-cases.json").rows("synthetic").first { it["name"] == "voice-section" }
        val a = measure("voice-section", MadeSong.of(case["song"] as Map<*, *>)).found
        var both = 0
        var either = 0
        for (w in a.vocals) for ((i, v) in w.curve.withIndex()) {
            val t = w.startSec + i / w.fps
            if (abs(t - 22.2) < 0.25 || abs(t - 44.4) < 0.25) continue
            val found = v >= 0.25
            val sung = t in 22.2..44.4
            if (found && sung) both++
            if (found || sung) either++
        }
        println("VOCALS overlap ${both.toDouble() / either}")
        assertTrue(both.toDouble() / either >= 0.8)
    }
}
