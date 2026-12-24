/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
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
 * a click or a drum kit, tempo by tempo, with a sung line and a held chord if asked for.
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
                val note = floor(s / NOTE_SEC).toInt()
                val into = s - note * NOTE_SEC
                val hz = 220 * 2.0.pow(NOTES[note % 6] / 12.0) * (1 + 0.02 * sin(2 * PI * 5.5 * s))
                phase += 2 * PI * hz / rate
                val tone = (1..14).sumOf { h ->
                    (0.02 + VOWELS[note % 2].sumOf { (at, width, gain) -> gain / (1 + ((h * hz - at) / width).pow(2)) }) * sin(h * phase)
                }
                x[i] += (0.2 * tone * minOf(1.0, into / 0.03, (NOTE_SEC - into) / 0.05)).toFloat()
            }
        }
        for (note in chord) {
            val hz = 440 * 2.0.pow((note - 69) / 12.0)
            for (i in x.indices) x[i] += (0.06 * sin(2 * PI * hz * i / rate) + 0.03 * sin(4 * PI * hz * i / rate)).toFloat()
        }
        return x
    }

    companion object {
        private const val NOTE_SEC = 0.5
        private val NOTES = listOf(0, 3, 5, 7, 5, 3)

        /** "ah" and "ee": each formant's frequency, half width and gain. */
        private val VOWELS = listOf(
            listOf(Triple(700, 110, 1.0), Triple(1220, 120, 0.5), Triple(2600, 160, 0.25)),
            listOf(Triple(300, 80, 1.0), Triple(2300, 150, 0.4), Triple(3000, 200, 0.3)),
        )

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

/** The folder with the app's models, laid out once for all tests. */
fun modelFolder(): File = models

private val models by lazy {
    java.nio.file.Files.createTempDirectory("models").toFile().also { dir ->
        Runtime.getRuntime().addShutdownHook(Thread { dir.deleteRecursively() })
        ModelFiles(dir).ensure()
    }
}

fun loadModels() = modelFolder().let { OnnxModels(File(it, "model_beat_this_final0_q8.onnx"), File(it, "fireredvad_aed.onnx")) }

/** A file of the rulebook, or a skipped test (-PrulebookSpec=<folder>). */
fun rulebook(name: String): Map<*, *> {
    val file = System.getenv("RULEBOOK_SPEC")?.let { File(it, "automix/$name") }
    Assume.assumeTrue("no rulebook (-PrulebookSpec=<folder>)", file?.isFile == true)
    return fork.automix.plan.ForkV2Json.parse(file!!.readText()) as Map<*, *>
}
