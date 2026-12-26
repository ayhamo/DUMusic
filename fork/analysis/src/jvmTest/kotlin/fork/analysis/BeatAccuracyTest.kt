/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
     * The grid and the bars may be that late and one frame off: 40 ms, a tenth of a beat. The model's numbers differ a little
     * by processor: at 140.2 BPM the grid is up to 19.8 ms off on one of GitHub's machines and 28.7 ms on another.
     */
    @Test
    fun wholeSongs() {
        for ((bpm, rate) in listOf(97.3 to 48_000, 123.45 to 44_100, 140.2 to 96_000)) {
            val song = MadeSong(200.0, "drums", listOf(MadeSong.Part(0.73, bpm)))
            val r = measure("drums-$bpm at $rate Hz", song, rate)
            val late = r.offMs.sorted()[r.offMs.size / 2]
            val near = r.offMs.count { abs(it - late) <= 20 }.toDouble() / r.offMs.size
            println("SPREAD $bpm: ${r.offMs.map { abs(it - late) }.average()} ms around $late ms, $near within 20 ms")
            assertTrue(abs(late) < 20, "$late ms late")
            assertTrue(near >= 0.95, "$near of the beats within 20 ms")
            assertTrue(abs(r.found.bpm - bpm) < 0.05, "opening ${r.found.bpm}")
            assertTrue(abs(r.found.tailGrid!!.bpm - bpm) < 0.05, "end ${r.found.tailGrid!!.bpm}")
            assertTrue(r.gridOffMs() < 40, "grid ${r.gridOffMs()} ms off")
            val bars = song.beats.filter { it.inBar == 0 }.map { it.at }
            for (first in listOf(r.found.firstDownbeatSec, r.found.tailGrid!!.firstDownbeatSec)) assertTrue(bars.any { abs(it - first) < 0.040 }, "bar at $first")
        }
    }

    @Test
    fun aVoiceIsHeardWhereItIsAndNowhereElse() {
        val rules = rulebook("analysis-cases.json")
        for (case in rules.rows("synthetic").filter { "vocals" in it["check"] as List<*> }) {
            val song = case["song"] as Map<*, *>
            val voice = (song["voice"] as? List<*>).orEmpty().map { v -> (v as List<*>).map { (it as Number).toDouble() } }
            val a = measure(case["name"] as String, MadeSong.of(song)).found
            var both = 0
            var either = 0
            for (w in a.vocals) for ((i, v) in w.curve.withIndex()) {
                val t = w.startSec + i / w.fps
                if (voice.any { (from, to) -> abs(t - from) < 0.25 || abs(t - to) < 0.25 }) continue
                val found = v >= 0.25
                val sung = voice.any { (from, to) -> t >= from && t < to }
                if (found && sung) both++
                if (found || sung) either++
            }
            val share = if (either == 0) 1.0 else both.toDouble() / either
            println("VOCALS ${case["name"]}: $share of $either frames")
            assertTrue(share >= 0.8, "${case["name"]}: $share")
        }
    }
}
