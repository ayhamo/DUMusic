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
package com.maxrave.media3.fork.automix

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import com.google.common.collect.ImmutableList
import fork.automix.mix.IncomingSong
import fork.automix.mix.OnePlayerMixer
import fork.automix.plan.ForkV2Automix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The processor inside Media3's own pipeline, driven the way DefaultAudioSink drives it. */
class AutomixAudioProcessorTest {
    private val seconds = 40.0

    private fun a(frame: Long, rate: Int) = (0.3 * sin(2 * PI * 440 * frame / rate)).toFloat()

    private fun b(frame: Long, rate: Int) = (0.3 * sin(2 * PI * 311 * frame / rate + 0.05 * sin(2 * PI * 0.7 * frame / rate))).toFloat()

    /** One player's audio: song frames in, what its AudioTrack would get out (left channel). */
    private inner class Sink(
        val rate: Int,
        val channels: Int,
        val float: Boolean,
        val startFrame: Long,
        val frames: Long,
        val song: (Long, Int) -> Float,
    ) {
        val processor = AutomixAudioProcessor()
        private val pipeline = AudioProcessingPipeline(ImmutableList.of(processor))
        val out = ArrayList<Float>()
        private var next = startFrame
        private var input: ByteBuffer = ByteBuffer.allocate(0)
        private var ended = false

        init {
            pipeline.configure(AudioFormat(rate, channels, if (float) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT))
            pipeline.flush(StreamMetadata.DEFAULT)
            pipeline.flush(StreamMetadata.DEFAULT)
            processor.anchorUs = Math.round(startFrame * 1e6 / rate)
        }

        val isEnded get() = pipeline.isEnded

        /** Plays until [target] frames are out (or the song ends). */
        fun playTo(target: Int) {
            var idle = 0
            while (out.size < target && !pipeline.isEnded) {
                val block = pipeline.output
                if (block.hasRemaining()) {
                    idle = 0
                    while (block.hasRemaining()) {
                        out += if (float) block.getFloat() else block.getShort() / 32768f
                        if (float) block.getFloat() else block.getShort()
                    }
                    continue
                }
                assertTrue("neither takes input nor gives output", idle++ < 3)
                if (!input.hasRemaining()) {
                    if (next >= startFrame + frames) {
                        if (!ended) pipeline.queueEndOfStream()
                        ended = true
                        continue
                    }
                    input = buffer(minOf(1111L, startFrame + frames - next).toInt())
                }
                val before = input.remaining()
                pipeline.queueInput(input)
                if (input.remaining() < before) idle = 0
            }
        }

        private fun buffer(n: Int): ByteBuffer {
            val buffer = ByteBuffer.allocateDirect(n * channels * if (float) 4 else 2).order(ByteOrder.nativeOrder())
            for (i in 0 until n) {
                val v = song(next + i, rate)
                repeat(channels) { if (float) buffer.putFloat(v) else buffer.putShort(Math.round(v * 32768f).toShort()) }
            }
            next += n
            buffer.flip()
            return buffer
        }
    }

    /** Two songs nobody analysed: the planner's plain crossfade, both at their own speed. */
    private fun mixer(rate: Int, inRate: Int = rate): OnePlayerMixer {
        val plan = ForkV2Automix.planShown("a", "b", null, null, seconds, 5.0)
        val song = IncomingSong(rate, 60.0)
        val mixer = OnePlayerMixer(plan, rate, song)
        song.begin(0.0, inRate)
        val block = FloatArray(2000)
        var at = 0L
        while (song.decodedTo < mixer.incomingUntil) {
            for (i in 0 until 1000) {
                block[2 * i] = b(at + i, inRate)
                block[2 * i + 1] = block[2 * i]
            }
            assertTrue(song.push(block, 1000))
            at += 1000
        }
        assertTrue(mixer.ready)
        return mixer
    }

    @Test
    fun aSongWithoutAMixIsCopiedAndAMonoOneGoesOnAsStereo() {
        for (float in listOf(false, true)) for (channels in 1..2) {
            val sink = Sink(48_000, channels, float, 0, 48_000, ::a)
            sink.playTo(Int.MAX_VALUE)
            assertEquals(48_000, sink.out.size)
            for (f in sink.out.indices) assertEquals(a(f.toLong(), 48_000), sink.out[f], 2e-5f)
        }
    }

    @Test
    fun theMixTakesOverUnheardAndPlaysOnPastTheSongsEnd() {
        for ((rate, inRate) in listOf(48_000 to 48_000, 44_100 to 48_000, 96_000 to 44_100)) for (float in listOf(false, true)) for (channels in 1..2) {
            val start = 3L * rate
            val sink = Sink(rate, channels, float, start, (seconds * rate).toLong() - start, ::a)
            val m = mixer(rate, inRate)
            assertTrue(sink.processor.arm(m))
            val end = (m.settledFrame + rate - start).toInt()
            sink.playTo(end)
            val name = "$rate/$channels/$float"
            assertTrue(name, sink.processor.holdsMix)
            assertTrue("$name: only ${sink.out.size} frames", sink.out.size >= end)
            // up to the blend it is the song, across the takeover too
            val t0 = ((m.transition.mix.takeoverSong + m.transition.mix.t0) * rate).toLong() - rate / 10
            assertTrue(t0 > m.startFrame)
            for (f in 0 until (t0 - start).toInt()) assertEquals("$name at $f", a(start + f, rate), sink.out[f], 5e-5f)
            // after it, the next song
            val shift = m.incomingShift!!
            for (f in (m.settledFrame - start).toInt() until end) assertEquals("$name at $f", sin(2 * PI * 311 * (start + f + shift) / rate + 0.05 * sin(2 * PI * 0.7 * (start + f + shift) / rate)).toFloat() * 0.3f, sink.out[f], 2e-3f)
        }
    }

    @Test
    fun theNextPlayerIsMovedIntoStepAndTakesOverOnTheSample() {
        val rate = 48_000
        val from = Sink(rate, 2, false, 0, (seconds * rate).toLong(), ::a)
        val m = mixer(rate)
        from.processor.arm(m)
        for (lateFrames in listOf(9_000L, -7_000L)) {
            val one = if (lateFrames > 0) from else Sink(rate, 2, false, 0, (seconds * rate).toLong(), ::a)
            val mix = if (lateFrames > 0) m else mixer(rate).also { one.processor.arm(it) }
            one.playTo((mix.settledFrame + 4096).toInt())
            val shift = mix.incomingShift!!
            // the next song's player: at the first player's frame [t0] it is about to play its first sample, off by lateFrames
            val t0 = one.out.size
            val to = Sink(rate, 2, false, t0 + shift - lateFrames, 20L * rate, ::b)
            to.processor.mute()
            to.playTo(rate / 2)
            assertTrue(to.out.all { it == 0f })
            to.processor.shift(lateFrames)
            to.playTo(rate)
            assertEquals(lateFrames, to.processor.shifted)
            // like Automix: a moment neither player has passed yet
            val at = maxOf(mix.position, to.processor.head - shift) + rate / 10
            to.processor.openAt(at + shift)
            mix.handOver(at)
            one.playTo((at + rate).toInt())
            to.playTo((at + rate - t0).toInt())
            var worst = 0f
            for (f in t0 until (at + rate).toInt()) worst = maxOf(worst, abs(one.out[f] + to.out[f - t0] - b(f + shift, rate)))
            println("HAND-OVER between players (off by $lateFrames frames): worst difference from the song %.1e".format(worst))
            assertTrue("$worst", worst < 1e-4)
            assertTrue(mix.finished)
        }
    }

    @Test
    fun aSeekDropsTheMixAndTheSongGoesOn() {
        val rate = 48_000
        val sink = Sink(rate, 2, false, 0, (seconds * rate).toLong(), ::a)
        val m = mixer(rate)
        sink.processor.arm(m)
        sink.playTo((m.startFrame + rate).toInt())
        assertTrue(sink.processor.holdsMix)
        val flushes = sink.processor.flushes
        sink.processor.flush(StreamMetadata.DEFAULT)
        assertFalse(sink.processor.holdsMix)
        assertEquals(flushes + 1, sink.processor.flushes)
    }

    @Test
    fun aMixArmedTooLateIsGivenUpNotPlayed() {
        val rate = 48_000
        val m = mixer(rate)
        val sink = Sink(rate, 2, false, m.startFrame + 10, rate.toLong(), ::a)
        sink.processor.arm(m)
        sink.playTo(Int.MAX_VALUE)
        assertFalse(sink.processor.holdsMix)
        for (f in sink.out.indices) assertEquals(a(m.startFrame + 10 + f, rate), sink.out[f], 2e-5f)
        assertFalse(sink.processor.arm(mixer(44_100)))
    }

    @Test
    fun aMixPlannedAnewAfterACancelledOneDoesNotGoOnInItsPlace() {
        val rate = 48_000
        val frames = (seconds * rate).toLong()
        val sink = Sink(rate, 2, false, 0, frames, ::a)
        val m = mixer(rate)
        sink.processor.arm(m)
        sink.playTo((m.startFrame + 4096).toInt())
        assertTrue(sink.processor.holdsMix)
        // cancelled inside it, and another one armed before the audio thread comes by again
        sink.processor.cancel()
        assertTrue(sink.processor.arm(mixer(rate)))
        sink.playTo(Int.MAX_VALUE)
        assertTrue(sink.isEnded)
        assertFalse("too late for the new one", sink.processor.holdsMix)
        for (back in 1..rate) assertEquals(a(frames - back, rate), sink.out[sink.out.size - back], 2e-5f)
    }

    @Test
    fun cancelledTheNextPlayerIsHeardAtOnce() {
        val sink = Sink(48_000, 2, false, 0, 96_000, ::b)
        sink.processor.mute()
        sink.playTo(48_000)
        sink.processor.open()
        sink.playTo(Int.MAX_VALUE)
        assertTrue(sink.isEnded)
        assertEquals(b(90_000, 48_000), sink.out[90_000], 2e-5f)
    }

    @Test
    fun songTimeLeavesTheCodecsPrimingOut() {
        val clock = SongClock()
        clock.offsetUs = 1_000_000
        clock.configured(Format.Builder().setSampleRate(48_000).setEncoderDelay(480).build())
        assertEquals(0L, clock.first(1_000_000)) // Media3 cuts the 10 ms off and counts from there
        assertNull(clock.first(1_020_000))
        assertEquals(20_000L, clock.raw(1_030_000))
        clock.flushed() // a seek: the priming is in the timestamps now
        assertEquals(4_990_000L, clock.first(6_000_000))
        assertEquals(-10_000L, clock.lateUs)
    }
}
