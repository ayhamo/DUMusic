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

import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assume

/** A song in memory, both channels the same. */
class Tape(private val mono: FloatArray, override val rate: Int = 44_100) : SongAudio {
    override val frames get() = mono.size.toLong()

    override fun read(from: Long, count: Int, into: FloatArray) {
        for (i in 0 until count * 2) into[i] = mono[from.toInt() + i / 2]
    }
}

/**
 * A made-up song whose beats are known exactly, rendered as the rulebook spells out (spec/automix/analysis-cases.md):
 * a click or a drum kit, tempo by tempo, with a voice-like tone and a held chord if asked for.
 */
class MadeSong(
    val sec: Double,
    private val kit: String,
    private val parts: List<Part>,
    private val voice: List<Pair<Double, Double>> = emptyList(),
    private val chord: List<Int> = emptyList(),
) {
    class Part(val from: Double, val bpm: Double)

    class Beat(val at: Double, val inBar: Int, val bpm: Double)

    val beats: List<Beat> =
        parts.flatMapIndexed { k, p ->
            val end = parts.getOrNull(k + 1)?.from ?: sec
            generateSequence(0) { it + 1 }.map { Beat(p.from + it * 60 / p.bpm, it % 4, p.bpm) }.takeWhile { it.at < end - 1e-9 }.toList()
        }

    private var seed = 1

    private fun noise(): Double {
        seed += 0x6d2b79f5
        var t = seed
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + (t xor (t ushr 7)) * (t or 61))
        return (t xor (t ushr 14)).toUInt().toDouble() / 4294967296.0 * 2 - 1
    }

    fun render(rate: Int = 44_100): FloatArray {
        seed = 1
        val x = FloatArray((sec * rate).roundToInt())
        fun add(at: Double, seconds: Double, wave: (Double) -> Double) {
            val from = (at * rate).roundToInt()
            var i = 0
            while (i < seconds * rate && from + i < x.size) {
                x[from + i] = (x[from + i] + wave(i.toDouble() / rate)).toFloat()
                i++
            }
        }
        fun highNoise(at: Double, seconds: Double, fade: Double, height: Double) {
            var before = 0.0
            add(at, seconds) { s -> noise().let { n -> (height * exp(-s / fade) * (n - before) / 2).also { before = n } } }
        }
        fun kick(at: Double) {
            var phase = 0.0
            add(at, 0.15) { s ->
                phase += 2 * PI * (50 + 100 * exp(-s / 0.04)) / rate
                0.9 * sin(phase) * exp(-s / 0.06)
            }
        }
        for (b in beats) {
            if (kit == "click") {
                val hz = if (b.inBar == 0) 1500 else 1000
                add(b.at, 0.03) { s -> 0.5 * sin(2 * PI * hz * s) * exp(-s / 0.008) }
                continue
            }
            val half = 30 / b.bpm
            when (b.inBar) {
                0 -> { kick(b.at); highNoise(b.at, 0.6, 0.15, 0.3) }
                2 -> kick(b.at + half)
                else -> add(b.at, 0.12) { s -> 0.5 * exp(-s / 0.04) * (0.7 * noise() + 0.3 * sin(2 * PI * 190 * s)) }
            }
            highNoise(b.at, 0.03, 0.008, 0.15)
            highNoise(b.at + half, 0.03, 0.008, 0.15)
        }
        for ((from, to) in voice) {
            var phase = 0.0
            for (i in (from * rate).roundToInt() until min(x.size, (to * rate).roundToInt())) {
                val s = i.toDouble() / rate
                phase += 2 * PI * 220 * (1 + 0.02 * sin(2 * PI * 5.5 * s)) / rate
                val tone = (1..8).sumOf { sin(it * phase) / it }
                x[i] += (0.1 * tone * (0.3 + 0.7 * max(0.0, sin(2 * PI * 4 * s)))).toFloat()
            }
        }
        for (note in chord) {
            val hz = 440 * 2.0.pow((note - 69) / 12.0)
            for (i in x.indices) x[i] += (0.06 * sin(2 * PI * hz * i / rate) + 0.03 * sin(4 * PI * hz * i / rate)).toFloat()
        }
        return x
    }

    companion object {
        fun of(song: Map<*, *>) =
            MadeSong(
                sec = song.number("sec"),
                kit = song["kit"] as String,
                parts = song.rows("parts").map { Part(it.number("from"), it.number("bpm")) },
                voice = (song["voice"] as? List<*>).orEmpty().map { v -> (v as List<*>).map { (it as Number).toDouble() }.let { it[0] to it[1] } },
                chord = (song["pad"] as? List<*>).orEmpty().map { (it as Number).toInt() },
            )
    }
}

fun Map<*, *>.number(name: String) = (this[name] as Number).toDouble()

fun Map<*, *>.rows(name: String) = (this[name] as? List<*>).orEmpty().map { it as Map<*, *> }

/** The folder with the models, or a skipped test (-PanalysisModels=<folder>). */
fun modelFolder(): File {
    val dir = System.getenv("ANALYSIS_MODELS")?.let(::File)
    Assume.assumeTrue("no models (-PanalysisModels=<folder>)", dir?.isDirectory == true)
    return dir!!
}

fun loadModels() = modelFolder().let { OnnxModels(File(it, "model_beat_this_final0_q8.onnx"), File(it, "model_vocals_umxhq_int8.onnx")) }

/** A file of the rulebook, or a skipped test (-PrulebookSpec=<folder>). */
fun rulebook(name: String): Map<*, *> {
    val file = System.getenv("RULEBOOK_SPEC")?.let { File(it, "automix/$name") }
    Assume.assumeTrue("no rulebook (-PrulebookSpec=<folder>)", file?.isFile == true)
    return fork.automix.plan.ForkV2Json.parse(file!!.readText()) as Map<*, *>
}
