/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.mix

import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin

/** One song's stereo samples by its own frame number at the mix's rate; what isn't there reads as silence. */
interface SongPcm {
    fun left(frame: Long): Float

    fun right(frame: Long): Float

    fun mono(frame: Long): Float
}

/** Several stretches of one song read as one. */
class JoinedPcm(private val parts: List<PcmWindow>) : SongPcm {
    private fun at(frame: Long): PcmWindow? {
        for (i in parts.indices) if (parts[i].holds(frame)) return parts[i]
        return null
    }

    override fun left(frame: Long) = at(frame)?.left(frame) ?: 0f

    override fun right(frame: Long) = at(frame)?.right(frame) ?: 0f

    override fun mono(frame: Long) = at(frame)?.mono(frame) ?: 0f
}

/**
 * Stereo samples of one song, addressed by the song's own frame number at the mix's rate. It holds the newest
 * [capacity] frames; what it doesn't hold reads as silence. One thread writes, another may read up to [end].
 */
class PcmWindow(private val capacity: Int) : SongPcm {
    private val left = FloatArray(capacity)
    private val right = FloatArray(capacity)
    private var origin = 0L

    @Volatile
    var end = 0L
        private set

    val start: Long get() = max(origin, end - capacity)

    /** Empties the window; the next frame written is song frame [at]. */
    fun startAt(at: Long) {
        origin = at
        end = at
    }

    /** Appends [frames] interleaved stereo frames of [samples], from frame [from]. */
    fun write(samples: FloatArray, from: Int, frames: Int) {
        var at = slot(end)
        for (f in from until from + frames) {
            left[at] = samples[2 * f]
            right[at] = samples[2 * f + 1]
            if (++at == capacity) at = 0
        }
        end += frames
    }

    override fun left(frame: Long): Float = if (holds(frame)) left[slot(frame)] else 0f

    override fun right(frame: Long): Float = if (holds(frame)) right[slot(frame)] else 0f

    override fun mono(frame: Long): Float = if (holds(frame)) slot(frame).let { left[it] + right[it] } else 0f

    fun holds(frame: Long) = frame < end && frame >= origin && frame >= end - capacity

    private fun slot(frame: Long) = ((frame - origin) % capacity).toInt()
}

/**
 * Streaming sample-rate conversion on exact positions: output frame n is input position n * [inRate] / [outRate], so
 * nothing drifts however long the song. A Blackman-windowed sinc, passed through untouched at equal rates.
 */
class Resampler(private val inRate: Int, private val outRate: Int) {
    private val scale = min(1.0, outRate.toDouble() / inRate) // the cut-off, lowered when the rate goes down
    private val half = (HALF_TAPS / scale).toInt() + 1
    private val phases: Int
    private val table: Array<FloatArray>
    private val step: Long // input frames per output frame, in 1/outRate-th frames after reduction
    private val unit: Long

    private var held = FloatArray(0) // stereo input from [heldFrom] on
    private var heldFrom = 0L
    private var heldFrames = 0
    private var next = 0L // the next output frame

    init {
        val g = gcd(inRate, outRate)
        step = (inRate / g).toLong()
        unit = (outRate / g).toLong()
        phases = min(unit, MAX_PHASES).toInt()
        table = Array(phases) { p ->
            val frac = p.toDouble() / phases
            val k = DoubleArray(2 * half) { i ->
                val x = i - half + 1 - frac
                val w = 0.42 + 0.5 * cos(PI * x / half) + 0.08 * cos(2 * PI * x / half)
                val y = PI * x * scale
                (if (y == 0.0) 1.0 else sin(y) / y) * w
            }
            val sum = k.sum()
            FloatArray(2 * half) { (k[it] / sum).toFloat() }
        }
    }

    /** The song's first input frame number; returns its first output frame. */
    fun startAt(inputFrame: Long): Long {
        heldFrom = inputFrame
        heldFrames = 0
        next = (inputFrame * unit + step - 1) / step
        return next
    }

    /** Converts [frames] stereo frames into [out], as many as they complete. [last]: nothing follows, flush the rest. */
    fun run(input: FloatArray, frames: Int, last: Boolean, out: PcmWindow) {
        if (inRate == outRate) {
            out.write(input, 0, frames)
            return
        }
        val tail = if (last) half else 0
        val total = heldFrames + frames + tail
        if (held.size < total * 2) held = held.copyOf(total * 2)
        input.copyInto(held, heldFrames * 2, 0, frames * 2)
        held.fill(0f, (heldFrames + frames) * 2, total * 2)
        heldFrames = total
        val count = FloatArray(2 * ((total * unit) / step + 2).toInt())
        var n = 0
        while (true) {
            val pos = next * step
            val at = pos / unit
            if (at + half >= heldFrom + heldFrames) break
            val kernel = table[((pos % unit) * phases / unit).toInt()]
            var l = 0f
            var r = 0f
            var i = ((at - half + 1 - heldFrom) * 2).toInt()
            for (k in kernel) {
                if (i >= 0) {
                    l += held[i] * k
                    r += held[i + 1] * k
                }
                i += 2
            }
            count[2 * n] = l
            count[2 * n + 1] = r
            n++
            next++
        }
        out.write(count, 0, n)
        val keep = max(heldFrom, next * step / unit - half + 1)
        val drop = min(heldFrames.toLong(), keep - heldFrom).toInt()
        held.copyInto(held, 0, drop * 2, heldFrames * 2)
        heldFrom += drop
        heldFrames -= drop
    }

    private companion object {
        const val HALF_TAPS = 16
        const val MAX_PHASES = 2048L

        tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
    }
}

/** The incoming song decoded ahead, at the mix's rate. The decoder's thread writes it, the audio thread reads it. */
class IncomingSong(val rate: Int, maxSeconds: Double) {
    val pcm = PcmWindow((maxSeconds * rate).toInt())
    private val room = pcm.let { (maxSeconds * rate).toLong() }
    private var resampler: Resampler? = null
    private var inRate = 0
    private var from = 0L

    /** Whether the song ended (or the room is full): nothing more comes. */
    @Volatile
    var complete = false
        private set

    /** The song second decoded up to. */
    val decodedTo: Double get() = pcm.end.toDouble() / rate

    fun begin(songSecond: Double, sampleRate: Int) {
        inRate = sampleRate
        resampler = Resampler(sampleRate, rate).also {
            from = it.startAt((songSecond * sampleRate).roundToLong())
            pcm.startAt(from)
        }
    }

    /** [frames] more stereo frames of the song. False: there is no room for them, stop decoding. */
    fun push(stereo: FloatArray, frames: Int): Boolean {
        if (complete) return false
        val converted = frames.toLong() * rate / inRate + 64
        if (pcm.end - from + converted > room) {
            complete = true
            return false
        }
        resampler?.run(stereo, frames, last = false, pcm)
        return true
    }

    fun finish() {
        if (!complete) resampler?.run(FloatArray(0), 0, last = true, pcm)
        complete = true
    }
}
