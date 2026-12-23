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

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import fork.automix.mix.OnePlayerMixer
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong

/**
 * A player's place in a mix, first in its processor chain. It counts the song's own frames and is one of three things:
 * - a copy, when nothing is planned (a mono song goes on as stereo, so a mix never changes the output's format);
 * - the outgoing song's side ([arm]): from the mixer's first frame on it plays the mixer's blocks instead of its input;
 * - the incoming song's side ([mute]): silent while the other player plays this song, moved into step by [shift], and
 *   faded in on an exact frame of the song by [openAt].
 *
 * The commands may come from any thread; everything else is the player's audio thread.
 */
@OptIn(UnstableApi::class)
internal class AutomixAudioProcessor : BaseAudioProcessor() {
    /** The song time of the first sample after a flush, set by [AutomixVoice] before that sample arrives. */
    @Volatile
    var anchorUs = 0L

    /** The input's rate, or 0 while it is one no mix can use. */
    @Volatile
    var sampleRate = 0
        private set

    /** Counts flushes: a plan made before a seek is no longer good after it. */
    @Volatile
    var flushes = 0
        private set

    private var frames = 0L // of input since the flush
    private var scratch = FloatArray(0)

    /** The song's frame the next input sample is. */
    @Volatile
    var head = 0L
        private set

    // ---- the outgoing song ----

    @Volatile
    private var armed: OnePlayerMixer? = null
    private var playing: OnePlayerMixer? = null // the one [listening] and [mixing] are about
    private var listening = false
    private var mixing = false
    private var block = FloatArray(0)

    /** Whether [arm]'s mixer is still to play or playing. It is dropped by a flush, or when its moment had already gone. */
    val holdsMix: Boolean get() = armed != null

    fun arm(mixer: OnePlayerMixer): Boolean {
        if (mixer.rate != sampleRate) return false
        armed = mixer
        return true
    }

    fun cancel() {
        armed = null
    }

    // ---- the incoming song ----

    @Volatile
    private var muted = false

    @Volatile
    private var openFrame = Long.MAX_VALUE
    private val toShift = AtomicLong()

    /** Frames the song is ahead of what the player believes: dropped (+) or added as silence (-). */
    @Volatile
    var shifted = 0L
        private set

    fun mute() {
        toShift.set(0)
        openFrame = Long.MAX_VALUE
        muted = true
    }

    /** Moves the song [by] frames on (or back, by waiting). Only while muted. */
    fun shift(by: Long) {
        toShift.set(by)
    }

    /** The song fades in from its frame [frame]. */
    fun openAt(frame: Long) {
        openFrame = frame
    }

    /** Heard again at once. */
    fun open() {
        muted = false
    }

    // ---- the player's audio thread ----

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val pcm = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!pcm || inputAudioFormat.channelCount > 2) return AudioFormat.NOT_SET.also { sampleRate = 0 }
        return AudioFormat(inputAudioFormat.sampleRate, 2, inputAudioFormat.encoding)
    }

    override fun onFlush(streamMetadata: StreamMetadata) {
        sampleRate = if (inputAudioFormat == AudioFormat.NOT_SET) 0 else inputAudioFormat.sampleRate
        frames = 0
        flushes++
        inputEnded = false
        armed = null
        listening = false
        mixing = false
        toShift.set(0)
        shifted = 0
    }

    override fun onReset() {
        sampleRate = 0
        armed = null
        muted = false
    }

    /** What is armed; a mixer that took another's place, or none, starts afresh. */
    private fun current(): OnePlayerMixer? {
        val mixer = armed
        if (mixer !== playing) {
            playing = mixer
            listening = false
            mixing = false
        }
        return mixer
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val available = inputBuffer.remaining() / inputAudioFormat.bytesPerFrame
        if (available == 0) return
        if (frames == 0L) head = Math.round(anchorUs * inputAudioFormat.sampleRate / 1e6)
        val mixer = current()
        when {
            mixer != null -> outgoing(mixer, inputBuffer, available)
            muted -> incoming(inputBuffer, available)
            else -> copy(inputBuffer, available)
        }
    }

    private fun outgoing(mixer: OnePlayerMixer, input: ByteBuffer, available: Int) {
        if (mixing) {
            if (!mixer.wantsOutgoing()) return
            val n = minOf(available, mixer.rate / 4)
            val at = head
            read(input, n)
            mixer.listen(at, scratch, 0, n)
            return
        }
        if (!listening && head > mixer.listenFrame) {
            armed = null // too late for it
            copy(input, available)
            return
        }
        val at = head
        val n = minOf(available.toLong(), mixer.startFrame - at).toInt()
        read(input, n)
        val from = maxOf(0L, mixer.listenFrame - at)
        if (from < n) {
            mixer.listen(at + from, scratch, from.toInt(), n - from.toInt())
            listening = true
        }
        write(scratch, n)
        if (at + n == mixer.startFrame) mixing = true
    }

    private fun incoming(input: ByteBuffer, available: Int) {
        var left = available
        val shift = toShift.get()
        if (shift < 0) {
            val n = minOf(-shift, 4096L).toInt()
            write(FloatArray(n * 2), n)
            shifted -= n
            toShift.compareAndSet(shift, shift + n)
            return
        }
        if (shift > 0) {
            val n = minOf(shift, available.toLong()).toInt()
            input.position(input.position() + n * inputAudioFormat.bytesPerFrame)
            advance(n)
            shifted += n
            toShift.compareAndSet(shift, shift - n)
            left -= n
            if (left == 0) return
        }
        val at = head
        val open = openFrame
        val fade = (OnePlayerMixer.FADE_SEC * inputAudioFormat.sampleRate).toFloat()
        read(input, left)
        for (f in 0 until left) {
            val g = ((at + f - open) / fade).coerceIn(0f, 1f)
            scratch[2 * f] *= g
            scratch[2 * f + 1] *= g
        }
        write(scratch, left)
        if (at + left - open > fade.toLong()) muted = false // not open + fade: that overflows while no frame is set
    }

    private fun copy(input: ByteBuffer, n: Int) {
        if (inputAudioFormat.channelCount == 2) {
            replaceOutputBuffer(input.remaining()).put(input).flip()
            advance(n)
        } else {
            read(input, n)
            write(scratch, n)
        }
    }

    override fun getOutput(): ByteBuffer {
        val mixer = current()
        if (mixing && mixer != null && !hasPendingOutput() && !mixer.wantsOutgoing() && !(inputEnded && mixer.finished)) {
            if (block.size < mixer.blockFrames * 2) block = FloatArray(mixer.blockFrames * 2)
            mixer.render(block)
            write(block, mixer.blockFrames)
        }
        return super.getOutput()
    }

    private var inputEnded = false

    override fun onQueueEndOfStream() {
        inputEnded = true
        val mixer = current()
        if (mixing) mixer?.endOutgoing()
    }

    override fun isEnded(): Boolean {
        val mixer = current()
        return super.isEnded() && (!mixing || mixer?.finished != false)
    }

    private fun advance(n: Int) {
        frames += n
        head += n
    }

    /** The next [n] frames of [input] into [scratch], as stereo floats. */
    private fun read(input: ByteBuffer, n: Int) {
        if (scratch.size < n * 2) scratch = FloatArray(n * 2)
        val float = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val mono = inputAudioFormat.channelCount == 1
        for (f in 0 until n) {
            val l = if (float) input.getFloat() else input.getShort() / 32768f
            scratch[2 * f] = l
            scratch[2 * f + 1] = if (mono) l else if (float) input.getFloat() else input.getShort() / 32768f
        }
        advance(n)
    }

    private fun write(samples: FloatArray, n: Int) {
        val out = replaceOutputBuffer(n * outputAudioFormat.bytesPerFrame)
        if (outputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
            for (i in 0 until n * 2) out.putFloat(samples[i])
        } else {
            for (i in 0 until n * 2) out.putShort(Math.round(samples[i] * 32768f).coerceIn(-32768, 32767).toShort())
        }
        out.flip()
    }
}
