/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.dsp

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Automix v2's echo out on the shelf (editor.md §5): a one-beat delay line fed the beat before the
 * catch with feedback 0.53 is that beat played again and again, each pass 0.53 of the last, under a
 * 10 ms dry cut, for 8 beats, the last 50 ms faded. Each repeat's edges are 5 ms.
 */
class ForkMixShelfEchoTest {

    private val rate = 1000
    private val beat = 0.1 // 100 frames

    private fun near(a: Float, b: Double, what: String) = assertTrue(abs(a - b) < 1e-3, "$what: want $b, got $a")

    @Test
    fun theBeatBeforeTheCatchRepeatsUnderTheDecay() {
        val shelf = ForkMixShelf()
        shelf.echoRecord()
        val before = FloatArray(300) { (it + 1) * 0.0003f } // quieter than the dry
        val heard = before.copyOf()
        shelf.process(heard, heard.size, 1, rate)
        for (i in heard.indices) near(heard[i], before[i].toDouble(), "untouched before the catch, frame $i")

        shelf.echoCatch(beat, 8.0, 0.53, 0.01)
        val after = FloatArray(900) { 0.5f }
        shelf.process(after, after.size, 1, rate)
        for (n in 0 until 900) {
            val want = if (n >= 800) 0.0 else {
                val dry = maxOf(0.0, 1 - n / 10.0) * 0.5
                val into = n % 100
                val pass = 0.53.pow(floor(n / 100.0)) * min(1.0, (800 - n) / 50.0)
                val lead = if (into > 95) before[100 + into] * 0.53 * (1 - (100 - into) / 5.0) else 0.0
                val wet = (before[200 + into] * min(1.0, (100 - into) / 5.0) * min(1.0, n / 5.0) + lead) * pass
                dry + wet
            }
            near(after[n], want, "frame $n after the catch")
        }
    }

    @Test
    fun aCatchWithoutTheWholeBeatOnlyCutsTheDrySound() {
        val shelf = ForkMixShelf()
        shelf.echoRecord()
        shelf.process(FloatArray(40) { 1f }, 40, 1, rate)
        shelf.echoCatch(beat, 8.0, 0.53, 0.01)
        val after = FloatArray(50) { 1f }
        shelf.process(after, after.size, 1, rate)
        for (n in after.indices) near(after[n], maxOf(0.0, 1 - n / 10.0), "frame $n")
    }

    @Test
    fun aLoudCatchIsLeftToTheMixersLimiter() {
        val shelf = ForkMixShelf()
        shelf.echoRecord()
        val before = FloatArray(200) { 0.95f }
        shelf.process(before, before.size, 1, rate)
        shelf.echoCatch(beat, 8.0, 0.53, 0.01)
        val after = FloatArray(800) { 0.95f }
        shelf.process(after, after.size, 1, rate)
        // the 10 ms overlap sums to 1.4 (+3.5 dB): OnePlayerMixer's limiter sees it coming (OnePlayerMixerTest)
        for (n in 0 until 10) near(after[n], 0.95 * (1 - n / 10.0) + 0.95 * min(1.0, n / 5.0), "frame $n")
        // then the repeats as they are: the last pass is 0.95 · 0.53^7
        for (n in 700 until 750) near(after[n], 0.95 * 0.53.pow(7), "repeat frame $n")
    }

    /** In the next song's beat (70 frames; this one's is 100): the last beat's first 70 frames, the first repeat on the catch. */
    @Test
    fun aShorterRepeatIsTheBeatsStart() = repeats(delay = 70, from = 100, feed = 70)

    /** Longer than this song's beat: the beat before the last, then nothing until the next repeat. */
    @Test
    fun aLongerRepeatIsTheWholeBeatAndAPause() = repeats(delay = 130, from = 200, feed = 100)

    private fun repeats(delay: Int, from: Int, feed: Int) {
        val shelf = ForkMixShelf()
        shelf.echoRecord()
        val before = FloatArray(400) { (it + 1) * 0.0002f }
        shelf.process(before.copyOf(), before.size, 1, rate)
        shelf.echoCatch(delay / 1000.0, 6.0, 0.53, 0.01, from / 1000.0, feed / 1000.0)
        val after = FloatArray(6 * delay + 50)
        shelf.process(after, after.size, 1, rate)
        for (n in after.indices) {
            val into = n % delay
            if (n < 5 || into in feed - 5 until feed || into >= delay - 5 || n in 6 * delay - 50 until 6 * delay) continue // the edges and the end's fade
            val want = if (n >= 6 * delay || into >= feed) 0.0 else before[400 - from + into] * 0.53.pow(n / delay)
            near(after[n], want, "frame $n after the catch")
        }
        for (n in 1 until 6 * delay) assertTrue(abs(after[n] - after[n - 1]) < 0.02, "a click at $n")
    }

    /** The mix's high-pass reaches the echo: it has no bass under the next song's. */
    @Test
    fun theRepeatsGoThroughTheHighPass() {
        fun loudness(highPass: Float, from: Int = 24_000, to: Int = 96_000): Double {
            val shelf = ForkMixShelf()
            shelf.echoRecord()
            val low = FloatArray(48_000) { (0.5 * kotlin.math.sin(2 * kotlin.math.PI * 50 * it / 48_000)).toFloat() }
            shelf.process(low, low.size, 1, 48_000)
            shelf.echoCatch(0.5, 8.0, 0.53, 0.01)
            shelf.set(0f, 0f, highPassHz = highPass)
            val after = FloatArray(96_000)
            shelf.process(after, after.size, 1, 48_000)
            return (from until to).sumOf { after[it].toDouble() * after[it] }
        }
        assertTrue(loudness(200f, 960, 4800) < 0.03 * loudness(ForkMixShelf.OFF_HZ, 960, 4800), "the first repeat's kick has its bass")
        assertTrue(loudness(200f) < 0.02 * loudness(ForkMixShelf.OFF_HZ), "50 Hz is ${loudness(200f) / loudness(ForkMixShelf.OFF_HZ)} of what it was")
    }

    /** A held tone goes from the song into its repeat without a step. */
    @Test
    fun theCatchHasNoClick() {
        val shelf = ForkMixShelf()
        shelf.echoRecord(48_000)
        val held = FloatArray(48_000) { 0.5f }
        shelf.process(held, held.size, 1, 48_000)
        shelf.echoCatch(0.5, 8.0, 0.53, 0.01)
        val after = FloatArray(4800) { 0.5f }
        shelf.process(after, after.size, 1, 48_000)
        var last = 0.5f
        for ((n, x) in after.withIndex()) {
            assertTrue(abs(x - last) < 0.01, "a step of ${x - last} at $n")
            last = x
        }
    }

    /** Two beats of a slow song at 192 kHz are all kept: the mixer asks before any sound has passed. */
    @Test
    fun aFastFilesTwoBeatsAreKept() {
        val shelf = ForkMixShelf()
        shelf.echoRecord(192_000)
        val sound = FloatArray(2 * 2 * 192_000) { 0.5f }
        shelf.process(sound, sound.size, 2, 192_000)
        shelf.echoCatch(1.0, 8.0, 0.53, 0.01, 1.7, 0.85)
        val after = FloatArray(2 * 19_200)
        shelf.process(after, after.size, 2, 192_000)
        near(after[after.size - 2], 0.5, "the repeat")
    }

    /** A non-finite feedback, cut or beat is no catch: a NaN feedback made every repeat NaN. The next real one still plays. */
    @Test
    fun aNonFiniteCatchIsIgnored() {
        val shelf = ForkMixShelf()
        shelf.echoRecord()
        shelf.process(FloatArray(200) { 0.2f }, 200, 1, rate)
        shelf.echoCatch(beat, 8.0, Double.NaN, 0.01)
        shelf.echoCatch(Double.POSITIVE_INFINITY, 8.0, 0.53, 0.01)
        val after = FloatArray(50) { 0.5f }
        shelf.process(after, after.size, 1, rate)
        for (n in after.indices) near(after[n], 0.5, "untouched, frame $n")
        shelf.echoCatch(beat, 8.0, 0.53, 0.01)
        val caught = FloatArray(50) { 0.5f }
        shelf.process(caught, caught.size, 1, rate)
        near(caught[20], 0.2, "the real catch plays (dry cut, repeat of the kept beat)")
    }
}
