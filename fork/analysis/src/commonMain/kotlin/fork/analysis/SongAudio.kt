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
 * averaged first. Returns the exact second of the first sample.
 */
internal fun SongAudio.mono(target: Int, from: Double, to: Double, wanted: StillWanted, each: (Float) -> Unit): Double {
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

/** Seconds [from] to [to] as stereo at [target] Hz, left and right in turn, exactly as many frames as asked for. */
internal fun SongAudio.stereo(target: Int, from: Double, to: Double): FloatArray {
    val wantedFrames = ((to - from) * target).toInt()
    val out = FloatArray(wantedFrames * 2)
    val window = PcmWindow(wantedFrames + 2 * target)
    val resampler = Resampler(rate, target)
    val start = (from * rate).roundToLong()
    val first = resampler.startAt(start)
    window.startAt(first)
    val count = min(frames - start, ((to - from) * rate).roundToLong()).toInt()
    val stereo = FloatArray(count * 2)
    read(start, count, stereo)
    resampler.run(stereo, count, last = true, window)
    for (i in 0 until wantedFrames) {
        out[2 * i] = window.left(first + i)
        out[2 * i + 1] = window.right(first + i)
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
