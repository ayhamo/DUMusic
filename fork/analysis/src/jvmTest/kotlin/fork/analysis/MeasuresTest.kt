/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import fork.automix.mix.PcmWindow
import fork.automix.mix.Resampler
import fork.automix.plan.ForkV2Analysis
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class MeasuresTest {
    private val rate = 22_050

    /** Chords as MIDI notes, a second each, over and over. */
    private fun chords(seconds: Int, rate: Int, vararg chords: List<Int>) =
        FloatArray(seconds * rate) { i ->
            val t = i.toDouble() / rate
            chords[t.toInt() % chords.size].sumOf { n -> (440 * 2.0.pow((n - 69) / 12.0)).let { hz -> 0.1 * sin(2 * PI * hz * t) + 0.03 * sin(4 * PI * hz * t) } }.toFloat()
        }

    private fun key(x: FloatArray) = ForkV2Analysis().also { a -> KeyFinder().apply { x.forEach(::push); finish(a) } }

    @Test
    fun keys() {
        for (up in 0..11) {
            val minor = arrayOf(listOf(57, 60, 64), listOf(50, 57, 62, 65), listOf(52, 56, 59, 64), listOf(57, 60, 64, 69)).map { c -> c.map { it + up } }.toTypedArray()
            val major = arrayOf(listOf(57, 61, 64), listOf(50, 57, 62, 66), listOf(52, 56, 59, 64), listOf(57, 61, 64, 69)).map { c -> c.map { it + up } }.toTypedArray()
            val a = key(chords(12, KeyFinder.RATE, *minor))
            val b = key(chords(12, KeyFinder.RATE, *major))
            val root = listOf("A", "Bb", "B", "C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab")[up]
            assertEquals("$root minor", a.keyName)
            assertEquals("$root major", b.keyName)
            assertTrue(a.keyConfidence > 0.6 && b.keyConfidence > 0.6, "${a.keyConfidence} ${b.keyConfidence}")
            assertEquals((8 + 7 * up - 1) % 12 + 1, a.camelotNum)
            assertEquals((11 + 7 * up - 1) % 12 + 1, b.camelotNum)
        }
        assertNull(key(FloatArray(KeyFinder.RATE)).keyName)
    }

    @Test
    fun loudnessOfATone() {
        val a = ForkV2Analysis().apply { durationSec = 10.0 }
        Levels(rate.toDouble()).apply { repeat(10 * rate) { push(0.1 * sin(2 * PI * 997 * it / rate)) }; finish(a) }
        // -23.0 dB of power, and the weighting's +0.7 dB at 997 Hz
        assertEquals(-22.3, a.loudnessCurve!!.values[50], 0.15)
    }

    @Test
    fun musicIntroAndOutro() {
        // 20 s quiet, 60 s loud, 20 s quiet, 5 s of nothing
        val a = ForkV2Analysis().apply { durationSec = 105.0; beatIntervalSec = 0.5 }
        Levels(rate.toDouble()).apply {
            repeat(105 * rate) { i ->
                val t = i.toDouble() / rate
                push((if (t < 20 || t in 80.0..100.0) 0.05 else if (t < 80) 0.5 else 0.0) * sin(2 * PI * 200 * t))
            }
            finish(a)
        }
        assertEquals(100.0, a.contentEndSec, 0.26)
        assertEquals(24.0, a.introEndSec, 8.0)
        assertEquals(80.0, a.outroStartSec, 8.0)
    }

    @Test
    fun bassAndNotes() {
        val a = ForkV2Analysis()
        val low = LowEnd(rate.toDouble())
        val pitches = Pitches(rate.toDouble())
        for (x in chords(20, rate, listOf(33, 45, 57))) { // A1, A2, A3
            low.push(x.toDouble())
            pitches.push(x)
        }
        low.finish(a)
        pitches.finish(a)
        assertTrue(a.subBassRatio < 0, "55 Hz and 110 Hz: ${a.subBassRatio}")
        assertEquals(1.0, a.bassCurve!!.values[40], 0.05)
        assertTrue(a.chroma!![9] > 0.9, "A: ${a.chroma!!.toList()}")
        assertEquals(1.0, a.chroma!!.sum(), 0.01)
    }

    @Test
    fun monoKeepsTheTime() {
        // a click at 3 s is at 3 s at every rate
        for (r in listOf(32_000, 44_100, 48_000, 88_200, 96_000)) {
            val x = FloatArray(6 * r).also { it[3 * r] = 1f }
            val out = Numbers()
            val first = Tape(x, r).mono(BeatSpectrogram.RATE, 1.7, 6.0, {}) { out += it.toDouble() }
            val v = out.toArray()
            val at = first + v.indices.maxBy { abs(v[it]) }.toDouble() / BeatSpectrogram.RATE
            assertEquals(3.0, at, 0.0001, "at $r Hz")
        }
    }

    /** Noise, another one on each side. */
    private class Noise(seconds: Int, override val rate: Int) : SongAudio {
        private val samples = Random(7).let { random -> FloatArray(seconds * rate * 2) { random.nextFloat() * 2 - 1 } }
        override val frames get() = samples.size / 2L

        override fun read(from: Long, count: Int, into: FloatArray) {
            samples.copyInto(into, 0, from.toInt() * 2, (from.toInt() + count) * 2)
        }
    }

    /** The whole window resampled in one piece. */
    private fun inOnePiece(song: SongAudio, target: Int, from: Double, to: Double): FloatArray {
        val wanted = ((to - from) * target).toInt()
        val window = PcmWindow(wanted + 2 * target)
        val resampler = Resampler(song.rate, target)
        val start = (from * song.rate).roundToLong()
        val first = resampler.startAt(start)
        window.startAt(first)
        val count = min(song.frames - start, ((to - from) * song.rate).roundToLong()).toInt()
        val stereo = FloatArray(count * 2)
        song.read(start, count, stereo)
        resampler.run(stereo, count, last = true, window)
        return FloatArray(wanted) { (window.left(first + it) + window.right(first + it)) / 2 }
    }

    @Test
    fun aWindowInPiecesIsTheWindowInOnePiece() {
        for (r in listOf(16_000, 44_100, 48_000)) {
            val song = Noise(9, r)
            for ((from, to) in listOf(0.0 to 4.3, 2.3456789 to 6.7, song.seconds - 4.3 to song.seconds)) {
                val whole = inOnePiece(song, VocalFeatures.RATE, from, to)
                assertContentEquals(whole, song.resampledMono(VocalFeatures.RATE, from, to), "$from to $to at $r Hz")
            }
        }
    }

    @Test
    fun theBeatModelHearsEverySample() {
        for (r in listOf(44_100, 48_000)) {
            val song = Noise(12, r)
            var heard = FloatArray(0)
            val model = object : BeatModel {
                override fun run(bands: FloatArray, frames: Int): BeatModel.Curves {
                    heard = bands
                    return BeatModel.Curves(FloatArray(frames), FloatArray(frames))
                }
            }
            for ((from, to) in listOf(0.0 to 12.0, 1.7 to 9.3)) {
                BeatFinder(model).beats(song, from, to) {}
                val samples = Numbers()
                song.mono(BeatSpectrogram.RATE, from, to, {}) { samples += it.toDouble() }
                assertContentEquals(BeatSpectrogram.of(FloatArray(samples.size) { samples[it].toFloat() }), heard, "$from to $to at $r Hz")
            }
        }
    }
}
