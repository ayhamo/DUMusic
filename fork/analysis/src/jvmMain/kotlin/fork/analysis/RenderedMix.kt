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

import fork.automix.mix.IncomingSong
import fork.automix.mix.OnePlayerMixer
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

    /** The incoming song's second at the file's second [sec], past [settled]. */
    fun incomingAt(sec: Double) = incomingAtSettled + (sec - settled) * incomingStep

    override fun close() {
        file.delete()
    }

    companion object {
        /** The outgoing song alone at the start: room to get in step. */
        const val LEAD_SEC = 12.0

        /** The incoming song alone at the end: room to get its own player in step. */
        const val ROOM_SEC = 15.0

        /** The file has the outgoing song's rate. Null when they don't hold what the plan needs. */
        fun render(from: SongAudio, to: SongAudio, plan: ForkV2Transition, file: File, wanted: StillWanted): RenderedMix? {
            val rate = from.rate
            val first = max(0.0, plan.incomingFirst - OnePlayerMixer.PRE_ROLL_SEC)
            val seconds = plan.incomingLast + ROOM_SEC + 2 - first
            val incoming = IncomingSong(rate, seconds)
            fill(incoming, to, (first * to.rate).roundToLong(), (seconds * to.rate).toLong(), wanted)
            val mixer = OnePlayerMixer(plan, rate, incoming)
            if (!mixer.ready || mixer.startFrame > from.frames) return null
            val start = max(0L, mixer.startFrame - (LEAD_SEC * rate).toLong())
            fun sec(frame: Long) = (frame - start).toDouble() / rate

            var frames = 0L
            var incomingAtSettled = 0.0
            file.outputStream().buffered(1 shl 16).use { out ->
                out.write(ByteArray(WAV_HEADER))
                val wav = Samples(out)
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
            java.io.RandomAccessFile(file, "rw").use { it.write(header(rate, frames)) }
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

        private fun header(rate: Int, frames: Long): ByteArray =
            ByteBuffer.allocate(WAV_HEADER).order(ByteOrder.LITTLE_ENDIAN).apply {
                val bytes = (frames * 4).toInt()
                put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray()).putInt(16)
                putShort(1).putShort(2).putInt(rate).putInt(rate * 4).putShort(4).putShort(16)
                put("data".toByteArray()).putInt(bytes)
            }.array()
    }

    private class Samples(private val out: OutputStream) {
        private var bytes = ByteArray(0)

        fun write(stereo: FloatArray, frames: Int) {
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
