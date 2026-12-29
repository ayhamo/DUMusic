/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import fork.automix.mix.PcmWindow
import fork.automix.mix.Resampler
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** A decoded song, read in pieces so that it never has to be in memory whole. */
interface SongAudio {
    val rate: Int
    val frames: Long

    /** Reads [count] stereo frames from frame [from] into [into], left and right in turn. All of them must exist. */
    fun read(from: Long, count: Int, into: FloatArray)
}

internal val SongAudio.seconds: Double get() = frames.toDouble() / rate

/** Called between small steps of work; throws when the song is no longer wanted. */
typealias StillWanted = () -> Unit

/**
 * The song as mono at [target] Hz from second [from] to [to], a second at a time. Whole multiples of the rate are
 * averaged first. Returns the exact second of the first sample. Inline, or every sample would become an object.
 */
internal inline fun SongAudio.mono(target: Int, from: Double, to: Double, wanted: StillWanted, each: (Float) -> Unit): Double {
    val fold = max(1, rate / target)
    var at = (from * rate / fold).roundToLong() * fold
    val end = min(frames, (to * rate).roundToLong())
    val resampler = Resampler(rate / fold, target)
    val window = PcmWindow(2 * target)
    val first = resampler.startAt(at / fold)
    window.startAt(first)
    var next = first
    val stereo = FloatArray(rate / fold * fold * 2)
    val folded = FloatArray(rate / fold * 2)
    while (at < end) {
        wanted()
        val count = min(end - at, (rate / fold * fold).toLong()).toInt()
        read(at, count, stereo)
        val n = count / fold
        for (i in 0 until n) {
            var sum = 0f
            for (k in 2 * i * fold until 2 * (i + 1) * fold) sum += stereo[k]
            folded[2 * i] = sum / (2 * fold)
            folded[2 * i + 1] = folded[2 * i]
        }
        at += count
        resampler.run(folded, n, last = at >= end, window)
        while (next < window.end) each(window.left(next++))
    }
    return first.toDouble() / target
}

/**
 * Seconds [from] to [to] at [target] Hz, exactly as many samples as asked for: resampled in stereo, a second at a time,
 * and then averaged.
 */
internal fun SongAudio.resampledMono(target: Int, from: Double, to: Double): FloatArray {
    val out = FloatArray(((to - from) * target).toInt())
    val window = PcmWindow(2 * target)
    val resampler = Resampler(rate, target)
    var at = (from * rate).roundToLong()
    val end = at + min(frames - at, ((to - from) * rate).roundToLong())
    val first = resampler.startAt(at)
    window.startAt(first)
    var next = first
    val stereo = FloatArray(rate * 2)
    while (at < end) {
        val count = min(end - at, rate.toLong()).toInt()
        read(at, count, stereo)
        at += count
        resampler.run(stereo, count, last = at >= end, window)
        while (next < window.end) {
            val i = next - first
            if (i < out.size) out[i.toInt()] = (window.left(next) + window.right(next)) / 2
            next++
        }
    }
    return out
}

/** The same song with every sample times [gain]. */
fun SongAudio.at(gain: Double): SongAudio = if (gain == 1.0) this else Quieter(this, gain.toFloat())

private class Quieter(private val song: SongAudio, private val gain: Float) : SongAudio by song {
    override fun read(from: Long, count: Int, into: FloatArray) {
        song.read(from, count, into)
        for (i in 0 until count * 2) into[i] *= gain
    }
}
