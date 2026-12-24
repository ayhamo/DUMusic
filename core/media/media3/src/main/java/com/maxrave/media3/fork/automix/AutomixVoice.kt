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
// Written for MusicFork in 2026 with code from SimpMusic.
package com.maxrave.media3.fork.automix

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioSink.AudioSinkConfig
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

/** One player as a mix sees it: its [processor], and which moment of its song is coming out of the speaker. */
@OptIn(UnstableApi::class)
internal class AutomixVoice {
    val processor = AutomixAudioProcessor()

    /** At [nanos] (System.nanoTime) the song's [songUs] was heard. */
    class Heard(val nanos: Long, val songUs: Long)

    @Volatile
    var heard: Heard? = null
        private set

    fun sink(delegate: AudioSink): AudioSink = Sink(delegate)

    private inner class Sink(delegate: AudioSink) : ForwardingAudioSink(delegate) {
        private val clock = SongClock()
        private var bufferUs = C.TIME_UNSET

        override fun configure(audioSinkConfig: AudioSinkConfig) {
            clock.configured(audioSinkConfig.format)
            super.configure(audioSinkConfig)
        }

        override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
            clock.offsetUs = outputStreamOffsetUs
            super.setOutputStreamOffsetUs(outputStreamOffsetUs)
        }

        override fun handleBuffer(
            buffer: ByteBuffer,
            presentationTimeUs: Long,
            encodedAccessUnitCount: Int,
        ): Boolean {
            // a change of speed flushes the processors alone: they then count on from the buffer that comes next
            val first = clock.first(presentationTimeUs)
            if (first != null) {
                processor.anchorUs = first
            } else if (presentationTimeUs != bufferUs) {
                processor.anchorUs = clock.raw(presentationTimeUs)
            }
            bufferUs = presentationTimeUs
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }

        override fun flush() {
            clock.flushed()
            heard = null
            super.flush()
        }

        override fun reset() {
            clock.flushed()
            heard = null
            super.reset()
        }

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
            val position = super.getCurrentPositionUs(sourceEnded)
            if (position == AudioSink.CURRENT_POSITION_NOT_SET) return position
            val rate = processor.sampleRate
            val shifted = if (rate > 0) processor.shifted * C.MICROS_PER_SECOND / rate else 0L
            heard = Heard(System.nanoTime(), position - clock.offsetUs + clock.lateUs + shifted)
            return position + shifted
        }
    }
}

/**
 * Turns the timestamps of decoded buffers into song time: from the first sample a listener hears of the whole song,
 * the codec's priming (AAC, Opus: some ms of nothing before the music) not counted. Media3 cuts the priming off after a
 * configure and counts from there, but leaves it in the timestamps after a seek; the difference is [lateUs].
 */
@OptIn(UnstableApi::class)
internal class SongClock {
    var offsetUs = 0L
    private var primingUs = 0L
    private var fresh = false
    private var waiting = true

    /** What to add to a player's position for the song time. */
    var lateUs = 0L
        private set

    fun configured(format: Format) {
        primingUs = if (format.sampleRate > 0) format.encoderDelay.coerceAtLeast(0) * C.MICROS_PER_SECOND / format.sampleRate else 0L
        fresh = true
    }

    fun flushed() {
        waiting = true
    }

    /** The song time of the first sample that reaches the processors, when this buffer brings it; else null. */
    fun first(presentationTimeUs: Long): Long? {
        if (!waiting) return null
        waiting = false
        lateUs = if (fresh) 0L else -primingUs
        fresh = false
        return presentationTimeUs - offsetUs + lateUs
    }

    /** The song time of a buffer nothing was cut from. */
    fun raw(presentationTimeUs: Long): Long = presentationTimeUs - offsetUs - primingUs
}
