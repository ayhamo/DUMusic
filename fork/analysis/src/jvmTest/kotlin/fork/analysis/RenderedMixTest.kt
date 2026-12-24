/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import fork.automix.plan.ForkV2Automix
import java.nio.file.Files
import kotlin.math.abs
import kotlin.math.sqrt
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
}
