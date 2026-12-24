/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import fork.automix.plan.ForkV2Json
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Assume
import org.junit.Test

class VocalSingerTest {
    @Test
    fun theModelsHalfIsThePlannersQuarter() {
        assertEquals(listOf(0.0, 0.2, 0.25, 0.625, 1.0), listOf(0.0, 0.4, 0.5, 0.75, 1.0).map(VocalSinger::sung))
    }

    @Test
    fun theCurveIsReadBetweenTheFramesAndHeldAtBothEnds() {
        val frames = 2220
        // speech rises by a thousandth a frame, singing stays under it
        val ramp = object : VocalModel {
            override fun run(features: FloatArray, frames: Int) = FloatArray(frames * 3) { if (it % 3 == 0) it / 3 / 10_000f else 0f }
        }
        val curve = VocalSinger(ramp).curve(FloatArray(400 + 160 * (frames - 1)))
        assertEquals(VocalSinger.CURVE_SIZE, curve.size)
        assertEquals(0f, curve[0])
        assertEquals((100 * 1024 / 44_100.0 * 100 - 1.25) / 20_000, curve[100].toDouble(), 1e-6)
        assertEquals((frames - 1) / 20_000.0, curve.last().toDouble(), 1e-6)
    }

    /** The rulebook's made-up second of sound, against Kaldi's own features and the model's own outputs. */
    @Test
    fun theRulebooksSoundComesOutTheSame() {
        val case = rulebook("singing-cases.json")
        var s = 7L
        val mono = FloatArray(16_000) { i ->
            s = (s * 1_103_515_245 + 12_345) and 0x7fffffff
            val t = i / 16_000.0
            val phase = 2 * PI * 220 * t + 3 * sin(2 * PI * 5.5 * t)
            if (i >= 14_400) 0f else ((1..8).sumOf { 0.2 / it * sin(it * phase) } + 0.02 * (s.toDouble() / 0x7fffffff * 2 - 1)).toFloat()
        }
        val frames = VocalFeatures.frames(mono.size)
        assertEquals((case["frames"] as Number).toInt(), frames)
        val features = VocalFeatures.of(mono)
        loadModels().use { models ->
            for ((name, found, width) in listOf(Triple("features", features, VocalFeatures.BANDS), Triple("probs", models.vocals.run(features, frames), 3))) {
                val off = (case[name] as Map<*, *>).maxOf { (frame, row) ->
                    (row as List<*>).withIndex().maxOf { (i, v) -> abs((v as Number).toDouble() - found[frame.toString().toInt() * width + i]) }
                }
                println("MEASURED SINGING CASE $name off $off")
                assertTrue(off < 0.01, "$name: $off")
            }
        }
    }

    /** Against FireRedVAD's own reference run; its song isn't in this repository. */
    @Test
    fun theReferenceSongComesOutTheSame() {
        val folder = System.getenv("RULEBOOK_SPEC")?.let { File(it, "fireredvad") }
        Assume.assumeTrue("no reference song", folder?.isDirectory == true)
        val reference = ForkV2Json.parse(File(folder, "reference.json").readText()) as Map<*, *>
        val wav = ByteBuffer.wrap(File(folder, "window.wav").readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val from = String(wav.array(), Charsets.ISO_8859_1).indexOf("data") + 8
        val mono = FloatArray((wav.capacity() - from) / 2) { wav.getShort(from + 2 * it) / 32_768f }
        assertEquals((reference["samples"] as Number).toInt(), mono.size)
        val frames = VocalFeatures.frames(mono.size)
        assertEquals((reference["frames"] as Number).toInt(), frames)

        fun rows(name: String) = (reference[name] as List<*>).map { row -> (row as List<*>).map { (it as Number).toDouble() } }
        val features = VocalFeatures.of(mono)
        val featuresOff = rows("features_after_cmvn_first_5_and_frame_1000").zip(listOf(0, 1, 2, 3, 4, 1000)).maxOf { (row, f) ->
            row.indices.maxOf { abs(row[it] - features[f * VocalFeatures.BANDS + it]) }
        }
        loadModels().use { models ->
            val out = models.vocals.run(features, frames)
            val outOff = rows("probs_speech_singing_music").withIndex().maxOf { (f, row) -> row.indices.maxOf { abs(row[it] - out[3 * f + it]) } }
            val wanted = (reference["curve_43fps_959"] as List<*>).map { (it as Number).toDouble() }
            val curve = VocalSinger(models.vocals).curve(mono)
            val same = wanted.indices.count { (wanted[it] >= 0.25) == (curve[it] >= 0.25f) } / wanted.size.toDouble()
            println("MEASURED SINGING features off $featuresOff, outputs off $outOff, same side $same, curve off ${wanted.indices.maxOf { abs(wanted[it] - curve[it]) }}")
            assertTrue(featuresOff < 0.01 && outOff < 0.01, "features $featuresOff, outputs $outOff")
            assertTrue(same >= 0.995, "$same")
        }
    }
}
