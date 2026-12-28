/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import fork.automix.plan.ForkV2Automix
import fork.automix.plan.ForkV2MixOverride
import java.nio.file.Files
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Test

/** From two songs nobody has seen to the file the PC plays: analysed, planned, rendered. */
class RenderedMixTest {
    @Test
    fun twoSongsBecomeOneFile() {
        val rate = 44_100
        // quiet enough for the mix's limiter to leave the songs alone: the kit alone is over full scale
        fun song(sec: Double, from: Double, bpm: Double) =
            Tape(MadeSong(sec, "drums", listOf(MadeSong.Part(from, bpm))).render().also { for (i in it.indices) it[i] *= 0.6f })
        val a = song(200.0, 0.4, 120.0)
        val b = song(190.0, 0.9, 124.0)
        val (x, y) = loadModels().use { m -> SongAnalyzer(m.beats, m.vocals).let { it.analyse("a", a) to it.analyse("b", b) } }
        val plan = assertNotNull(ForkV2Automix.planShown("a", "b", x, y, 200.0, 30.0), "a plan")
        val file = Files.createTempFile("mix", ".wav").toFile()
        val mix = assertNotNull(RenderedMix.render(a, b, plan, file) {})
        println("MIX $plan: from ${mix.outgoingAtStart} s, taken over at ${mix.takeover}, next heard ${mix.entry}, settled ${mix.settled}, end ${mix.end}")
        assertEquals(20.0, mix.mixSecondOf(mix.secondOf(20.0)), 1e-9)
        assertTrue(mix.takeover <= mix.entry && mix.entry < mix.settled && mix.settled + 10 < mix.end)

        val bytes = file.readBytes()
        assertTrue(abs((bytes.size - 44) / 4 - mix.end * rate) < 2)
        fun wav(second: Double, i: Int): Float {
            val at = 44 + ((second * rate).toLong().toInt() + i) * 4
            return ((bytes[at].toInt() and 255) or (bytes[at + 1].toInt() shl 8)).toShort() / 32768f
        }
        fun like(song: Tape, songSecond: Double, second: Double): Double {
            val s = FloatArray(2 * rate)
            song.read(Math.round(songSecond * rate), rate, s)
            return sqrt((0 until rate).sumOf { i -> (wav(second, i) - s[2 * i].coerceIn(-1f, 1f)).toDouble().let { it * it } } / rate)
        }
        // whole frames on both sides, or the samples would not line up
        val inFrames = Math.round((mix.settled + 1) * rate) / rate.toDouble()
        val before = like(a, mix.outgoingAtStart + 2, 2.0)
        val after = like(b, mix.incomingAt(inFrames), inFrames + 1e-7)
        println("MIX differs from the songs by $before before and $after after")
        assertTrue(before < 1e-3 && after < 1e-3)
        mix.close()
        assertTrue(!file.exists())
    }

    /**
     * What was checked by ear and by recording before every release: a real plan played with one deep note in place of each
     * song. A note has nothing to hide a fault behind: a gap or a rough join is a dip in it, a click is heard far above it.
     */
    @Test
    fun aWholeMixHasNoGapClickOrRoughJoin() {
        val rate = 44_100
        fun drums(bpm: Double) = Tape(MadeSong(190.0, "drums", listOf(MadeSong.Part(0.4, bpm))).render())
        val (x, y) = loadModels().use { m -> SongAnalyzer(m.beats, m.vocals).let { it.analyse("a", drums(106.0)) to it.analyse("b", drums(112.6)) } }
        val plan = assertNotNull(ForkV2Automix.planShown("a", "b", x, y, 190.0, 30.0, ForkV2MixOverride().apply { preset = "blend"; bars = 8 }))
        val hz = 33.0
        val note = Tape(FloatArray(190 * rate) { (0.4 * sin(2 * PI * hz * it / rate)).toFloat() })
        val none = Tape(FloatArray(190 * rate))
        val changed = plan.mix.out.knotT.indices.drop(1).any { i -> abs((plan.mix.out.knotP[i] - plan.mix.out.knotP[i - 1]) / (plan.mix.out.knotT[i] - plan.mix.out.knotT[i - 1]) - 1) > 0.02 }
        assertTrue(changed, "a mix that changes the first song's speed: $plan")
        for ((name, from, to) in listOf(Triple("first", note, none), Triple("next", none, note))) {
            val file = Files.createTempFile("mix", ".wav").toFile()
            val mix = assertNotNull(RenderedMix.render(from, to, plan, file, floats = true) {})
            val samples = java.nio.ByteBuffer.wrap(file.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN).position(44).slice().order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            val left = FloatArray(samples.limit() / 2) { samples.get(2 * it) }
            mix.close()
            // two waves at a time, against the ones around them: a fader moves slowly
            val waves = (2 * rate / hz).toInt()
            val loud = left.toList().chunked(waves).filter { it.size == waves }.map { w -> sqrt(w.sumOf { (it * it).toDouble() } / waves) }
            val around = { i: Int -> loud.subList(maxOf(0, i - 4), minOf(loud.size, i + 5)).sorted().let { it[it.size / 2] } }
            val heard = loud.indices.drop(4).dropLast(4).filter { around(it) > 0.01 }
            val dip = heard.minBy { loud[it] / around(it) }
            // the steps between samples of the steps between samples: a deep note has next to none
            val click = (2 until left.size - 2).maxOf { abs(left[it - 2] - 4 * left[it - 1] + 6 * left[it] - 4 * left[it + 1] + left[it + 2]) }
            println("NOTE $name: quietest ${"%.1f".format(100 * loud[dip] / around(dip))}% at ${"%.2f".format(dip * waves / rate.toDouble())} s, sharpest step ${"%.1f".format(20 * log10(click + 1e-12))} dB, ${heard.size} parts")
            assertTrue(heard.size > 200, "it is heard")
            assertTrue(loud[dip] > 0.99 * around(dip), "$name song: a gap or rough join at ${dip * waves / rate.toDouble()} s")
            assertTrue(click < 0.004, "$name song: a click of $click")
        }
    }

    /** A loud master decodes to more than full scale; cut off there, every such peak clicks. */
    @Test
    fun aLoudSongsPeaksAreKept() {
        val rate = 44_100
        fun loud(bpm: Double) =
            Tape(MadeSong(190.0, "drums", listOf(MadeSong.Part(0.4, bpm))).render().also { t -> t.maxOf { abs(it) }.let { top -> for (i in t.indices) t[i] *= 1.3f / top } })
        val a = loud(120.0)
        val b = loud(124.0)
        val (x, y) = loadModels().use { m -> SongAnalyzer(m.beats, m.vocals).let { it.analyse("a", a) to it.analyse("b", b) } }
        val plan = assertNotNull(ForkV2Automix.planShown("a", "b", x, y, 190.0, 30.0))
        val made = Files.createTempFile("mix", ".wav").toFile()
        val mix = assertNotNull(RenderedMix.render(a, b, plan, made, floats = true) {})
        val head = java.nio.ByteBuffer.wrap(made.inputStream().use { it.readNBytes(44) }).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(listOf(3, 2, 8, 32), listOf(20, 22, 32, 34).map { head.getShort(it).toInt() })
        assertEquals(made.length() - 44, head.getInt(40).toLong())
        // the same bytes as a decoded song's file, but for the header's 5.5 frames
        val samples = Files.createTempFile("mix", ".pcm").toFile().also { it.writeBytes(made.readBytes().copyOfRange(44, made.length().toInt())) }
        PcmFile(samples, rate, floats = true).use { heard ->
            val got = FloatArray(4 * rate)
            val own = FloatArray(4 * rate)
            heard.read(rate.toLong(), 2 * rate, got)
            a.read(Math.round(mix.outgoingAtStart * rate) + rate, 2 * rate, own)
            assertTrue(own.maxOf { abs(it) } > 1.1f, "loud enough to be cut")
            assertTrue(got.indices.all { abs(got[it] - own[it]) < 1e-6 }, "the outgoing song as it is")
        }
        mix.close()
    }
}
