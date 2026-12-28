/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.mix

import fork.automix.plan.ForkV2Mix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TempoDeckTest {
    /** A deep note played 6% slower: its loudness must hold, or it is heard as a rough crackle. */
    @Test
    fun aDeepNoteIsStretchedSmoothly() {
        val rate = 44_100
        for (hz in listOf(33.0, 38.0, 46.0, 55.0, 73.0, 98.0)) {
            val seconds = 20
            val song = PcmWindow(seconds * rate)
            song.write(FloatArray(2 * seconds * rate) { (0.5 * sin(2 * PI * hz * (it / 2) / rate)).toFloat() }, 0, seconds * rate)
            val slower =
                ForkV2Mix.Deck().apply {
                    knotT = doubleArrayOf(0.0, 15.0)
                    knotP = doubleArrayOf(0.0, 15.0 * 0.94)
                }
            val deck = TempoDeck(song, slower, rate)
            val out = FloatArray(2 * 64)
            val heard = ArrayList<Float>()
            var at = rate.toLong()
            while (at < 12L * rate) {
                deck.render(at, 64, out)
                for (i in 0 until 64) heard += out[2 * i]
                at += 64
            }
            // over two waves a steady note has one loudness
            val waves = (2 * rate / hz).toInt()
            val loud = heard.chunked(waves).filter { it.size == waves }.map { w -> sqrt(w.sumOf { (it * it).toDouble() } / waves) }.drop(2)
            val steady = 0.5 / sqrt(2.0)
            val worst = loud.maxOf { abs(it - steady) / steady }
            println("DECK $hz Hz: off by ${(worst * 1000).toInt() / 10.0}%")
            assertTrue(worst < 0.02, "$hz Hz: $worst") // 4 to 6% when a grain could move 5 ms only; 38 Hz needs over 13 ms
        }
    }

    /** A cue may play a song at up to x2: also there every grain is fitted to the one before. */
    @Test
    fun aFastCueIsSmoothToo() {
        val rate = 44_100
        for (hz in listOf(33.0, 38.0, 46.0, 98.0)) for (speed in listOf(1.7, 1.9, 2.0)) {
            val song = PcmWindow(30 * rate)
            song.write(FloatArray(60 * rate) { (0.5 * sin(2 * PI * hz * (it / 2) / rate)).toFloat() }, 0, 30 * rate)
            val fast =
                ForkV2Mix.Deck().apply {
                    knotT = doubleArrayOf(0.0, 14.0)
                    knotP = doubleArrayOf(0.0, 14.0 * speed)
                }
            val deck = TempoDeck(song, fast, rate)
            val out = FloatArray(2 * 64)
            val heard = ArrayList<Float>()
            for (at in rate.toLong() until 12L * rate step 64) {
                deck.render(at, 64, out)
                for (i in 0 until 64) heard += out[2 * i]
            }
            val waves = (2 * rate / hz).toInt()
            val worst = heard.chunked(waves).dropLast(1).drop(2).minOf { w -> sqrt(w.sumOf { (it * it).toDouble() } / waves) } / (0.5 / sqrt(2.0))
            println("DECK $hz Hz x$speed: quietest ${(worst * 100).toInt()}%")
            assertTrue(worst > 0.95, "$hz Hz x$speed: $worst")
        }
    }

    /** The hand-over goes by where the song is 0.1 s after its last knot: from there on it must not be moved again. */
    @Test
    fun atItsOwnSpeedAgainASongStaysWhereItIs() {
        val rate = 44_100
        var furthest = 0.0
        for (run in 0 until 24) {
            val notes = List(4) { 48.0 * (1 + run * 0.037) * listOf(1.0, 1.189, 1.498, 2.0)[it] }
            val song = PcmWindow(16 * rate)
            song.write(FloatArray(32 * rate) { i -> notes.sumOf { 0.15 * sin(2 * PI * it * (i / 2) / rate) }.toFloat() }, 0, 16 * rate)
            val back = 4.0 + run * 0.013
            val deck =
                ForkV2Mix.Deck().apply {
                    knotT = doubleArrayOf(0.0, back)
                    knotP = doubleArrayOf(1.0, 1.0 + back * 0.94)
                    runOn = true
                }
            val played = TempoDeck(song, deck, rate)
            val out = FloatArray(128)
            var at = 0L
            var settled: Long? = null
            while (at < 9L * rate) {
                played.render(at, 64, out)
                at += 64
                if (at < (back + 0.1) * rate) continue
                val shift = played.next - at
                if (settled == null) settled = shift
                assertEquals(settled, shift, "run $run moved at ${at / rate.toDouble()} s")
            }
            furthest = maxOf(furthest, abs(settled!! + at - deck.unwrappedAt(at / rate.toDouble()) * rate) / rate)
        }
        assertTrue(furthest < 0.0051, "off the plan by $furthest s")
    }
}
