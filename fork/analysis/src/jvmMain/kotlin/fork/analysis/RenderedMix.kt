/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import fork.automix.mix.DecodedPart
import fork.automix.mix.IncomingSong
import fork.automix.mix.OnePlayerMixer
import fork.automix.mix.SongPart
import fork.automix.mix.SongParts
import fork.automix.plan.ForkV2Transition
import java.io.Closeable
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * A whole transition as one sound file, for a player that can't mix inside itself (mpv). It opens with the outgoing
 * song as it is and ends with the incoming song as it is, so a player can step in and out of it unheard.
 */
class RenderedMix private constructor(
    val file: File,
    /** The outgoing song's second at the file's start. */
    val outgoingAtStart: Double,
    /** File seconds: the outgoing song plays unchanged up to here. */
    val takeover: Double,
    /** The incoming song is first heard. */
    val entry: Double,
    /** From here on the incoming song plays at its own speed ... */
    val settled: Double,
    /** ... from this second of it ... */
    private val incomingAtSettled: Double,
    /** ... up to here. */
    val end: Double,
    /** The speed to play the file at: the outgoing song's playlist speed. */
    val pace: Double,
    private val incomingStep: Double,
) : Closeable {
    /** The file's second at mix second [mixSec]. */
    fun secondOf(mixSec: Double) = takeover + (mixSec - OnePlayerMixer.START_SEC) * pace

    /** The mix second at the file's second [sec]. */
    fun mixSecondOf(sec: Double) = OnePlayerMixer.START_SEC + (sec - takeover) / pace

    /** The incoming song's second at the file's second [sec], past [settled]. */
    fun incomingAt(sec: Double) = incomingAtSettled + (sec - settled) * incomingStep

    override fun close() {
        file.delete()
    }

    companion object {
        /** The outgoing song alone at the start: room to get in step. */
        const val LEAD_SEC = 12.0

        /** The incoming song alone at the end: 20 s for its own player to load, the rest to get it in step. */
        const val ROOM_SEC = OnePlayerMixer.HAND_OVER_ROOM_SEC

        /**
         * The file has the outgoing song's rate. Null when they don't hold what the plan needs. [floats]: its samples keep
         * the peaks over full scale that the songs have; in 16 bits they are cut off.
         */
        fun render(from: SongAudio, to: SongAudio, plan: ForkV2Transition, file: File, floats: Boolean = false, wanted: StillWanted): RenderedMix? {
            val rate = from.rate
            val parts = SongParts(plan)
            fun decoded(part: SongPart) =
                DecodedPart(part, IncomingSong(rate, part.seconds)).also {
                    val song = if (part.outgoing) from else to
                    fill(it.song, song, (part.from * song.rate).roundToLong(), (part.seconds * song.rate).toLong(), wanted)
                }
            val mixer = OnePlayerMixer(plan, rate, decoded(parts.incoming).song, parts.others.map(::decoded))
            if (!mixer.ready || mixer.startFrame > from.frames) return null
            val start = max(0L, mixer.startFrame - (LEAD_SEC * rate).toLong())
            fun sec(frame: Long) = (frame - start).toDouble() / rate

            var frames = 0L
            var incomingAtSettled = 0.0
            file.outputStream().buffered(1 shl 16).use { out ->
                out.write(ByteArray(WAV_HEADER))
                val wav = Samples(out, floats)
                val block = FloatArray(rate / 4 * 2)
                var at = start
                fun next(most: Long): Int {
                    val n = min(min(most, (block.size / 2).toLong()), from.frames - at).toInt()
                    if (n <= 0) return 0
                    from.read(at, n, block)
                    val heard = max(0L, mixer.listenFrame - at)
                    if (heard < n) mixer.listen(at + heard, block, heard.toInt(), n - heard.toInt())
                    at += n
                    return n
                }
                while (at < mixer.startFrame) wav.write(block, next(mixer.startFrame - at))
                val mixed = FloatArray(mixer.blockFrames * 2)
                var last = Long.MAX_VALUE
                while (mixer.position + mixer.blockFrames <= last) {
                    wanted()
                    while (mixer.wantsOutgoing()) if (next(Long.MAX_VALUE) == 0) mixer.endOutgoing()
                    mixer.render(mixed)
                    wav.write(mixed, mixer.blockFrames)
                    mixer.incomingAt(mixer.settledFrame)?.let {
                        incomingAtSettled = it / rate
                        last = min(mixer.settledFrame + (ROOM_SEC * rate).toLong(), mixer.lastFrame - rate / 10)
                    }
                }
                frames = mixer.position - start
            }
            java.io.RandomAccessFile(file, "rw").use { it.write(header(rate, frames, floats)) }
            return RenderedMix(
                file = file,
                outgoingAtStart = start.toDouble() / rate,
                takeover = sec(mixer.startFrame),
                entry = sec(mixer.entryFrame),
                settled = sec(mixer.settledFrame),
                incomingAtSettled = incomingAtSettled,
                end = frames.toDouble() / rate,
                pace = plan.pace,
                incomingStep = plan.incomingPace / plan.pace,
            )
        }

        private fun fill(into: IncomingSong, song: SongAudio, from: Long, count: Long, wanted: StillWanted) {
            into.begin(from.toDouble() / song.rate, song.rate)
            val block = FloatArray(song.rate * 2)
            var at = from
            val end = min(song.frames, from + count)
            while (at < end) {
                wanted()
                val n = min(end - at, song.rate.toLong()).toInt()
                song.read(at, n, block)
                if (!into.push(block, n)) break
                at += n
            }
            into.finish()
        }

        private const val WAV_HEADER = 44

        private fun header(rate: Int, frames: Long, floats: Boolean): ByteArray =
            ByteBuffer.allocate(WAV_HEADER).order(ByteOrder.LITTLE_ENDIAN).apply {
                val sample = if (floats) 4 else 2
                val bytes = (frames * 2 * sample).toInt()
                put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray()).putInt(16)
                putShort(if (floats) 3 else 1).putShort(2).putInt(rate).putInt(rate * 2 * sample).putShort((2 * sample).toShort()).putShort((8 * sample).toShort())
                put("data".toByteArray()).putInt(bytes)
            }.array()
    }

    private class Samples(private val out: OutputStream, private val floats: Boolean) {
        private var bytes = ByteArray(0)

        fun write(stereo: FloatArray, frames: Int) {
            if (floats) {
                if (bytes.size < frames * 8) bytes = ByteArray(frames * 8)
                ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().put(stereo, 0, frames * 2)
                return out.write(bytes, 0, frames * 8)
            }
            if (bytes.size < frames * 4) bytes = ByteArray(frames * 4)
            for (i in 0 until frames * 2) {
                val v = (stereo[i] * 32768f).roundToInt().coerceIn(-32768, 32767)
                bytes[2 * i] = v.toByte()
                bytes[2 * i + 1] = (v shr 8).toByte()
            }
            out.write(bytes, 0, frames * 4)
        }
    }
}
