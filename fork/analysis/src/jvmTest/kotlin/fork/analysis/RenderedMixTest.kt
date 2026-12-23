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
        val a = Tape(MadeSong(200.0, "drums", listOf(MadeSong.Part(0.4, 120.0))).render())
        val b = Tape(MadeSong(190.0, "drums", listOf(MadeSong.Part(0.9, 124.0))).render())
        val (x, y) = loadModels().use { m -> SongAnalyzer(m.beats, m.vocals).let { it.analyse("a", a) to it.analyse("b", b) } }
        val plan = assertNotNull(ForkV2Automix.planBlend("a", "b", x, y, 200.0, 30.0), "a plan")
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
        val after = like(b, inFrames + mix.incomingShift, inFrames + 1e-7)
        println("MIX differs from the songs by $before before and $after after")
        assertTrue(before < 1e-3 && after < 1e-3)
        mix.close()
        assertTrue(!file.exists())
    }
}
