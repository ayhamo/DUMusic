/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import fork.automix.plan.ForkV2Analysis.BeatSide
import fork.automix.plan.ForkV2Analysis.VocalWindow
import kotlin.math.max
import kotlin.math.min

/** Beat This! (CPJKU, ISMIR 2024): how likely each of [frames] frames is a beat, and a bar's first beat. */
interface BeatModel {
    class Curves(val beat: FloatArray, val bar: FloatArray)

    fun run(bands: FloatArray, frames: Int): Curves
}

/** FireRedVAD's audio event model (FireRedTeam): how much speech, singing and music there is, every 10 ms. */
interface VocalModel {
    /** [features] from [VocalFeatures]; three values a frame, speech, singing and music. */
    fun run(features: FloatArray, frames: Int): FloatArray
}

/** Runs the beat model over a stretch of a song, half a minute at a time as it was trained. */
internal class BeatFinder(private val model: BeatModel) {
    fun beats(song: SongAudio, from: Double, to: Double, wanted: StillWanted): BeatSide? {
        var samples = FloatArray(((to - from) * BeatSpectrogram.RATE).toInt() + BeatSpectrogram.RATE)
        var n = 0
        val start = song.mono(BeatSpectrogram.RATE, from, to, wanted) {
            if (n == samples.size) samples = samples.copyOf(n * 2)
            samples[n++] = it
        }
        val bands = BeatSpectrogram.of(if (n == samples.size) samples else samples.copyOf(n))
        val frames = bands.size / BeatSpectrogram.BANDS
        if (frames == 0) return null
        val beat = FloatArray(frames)
        val bar = FloatArray(frames)
        var at = 0
        while (true) {
            wanted()
            val count = min(CHUNK, frames - at)
            if (at > 0 && count <= 2 * EDGE) break
            val part = model.run(bands.copyOfRange(at * BeatSpectrogram.BANDS, (at + count) * BeatSpectrogram.BANDS), count)
            val last = at + count == frames
            // the model is unsure at a chunk's edges; the neighbour covers them
            for (i in (if (at == 0) 0 else EDGE) until (if (last) count else count - EDGE)) {
                beat[at + i] = part.beat[i]
                bar[at + i] = part.bar[i]
            }
            if (last) break
            at += CHUNK - 2 * EDGE
        }
        return BeatGrid.beats(beat, bar, start)
    }

    private companion object {
        const val CHUNK = 1500
        const val EDGE = 6
    }
}

/** How much of the singing range (200 Hz to 4 kHz) is voice, over windows at the song's start and end. */
internal class VocalSinger(private val model: VocalModel) {
    fun voice(song: SongAudio, from: Double): VocalWindow {
        return VocalWindow().apply {
            startSec = from
            fps = CURVE_RATE
            curve = curve(song.resampledMono(VocalFeatures.RATE, from, from + WINDOW_SEC))
        }
    }

    /** A window's curve from its samples at [VocalFeatures.RATE]. */
    fun curve(mono: FloatArray): FloatArray {
        val frames = VocalFeatures.frames(mono.size)
        val out = model.run(VocalFeatures.of(mono), frames)
        val sung = DoubleArray(frames) { sung(max(out[3 * it], out[3 * it + 1]).toDouble()) }
        return FloatArray(CURVE_SIZE) { k ->
            val at = (k / CURVE_RATE * VocalFeatures.RATE / VocalFeatures.HOP - FRAME_CENTRE).coerceIn(0.0, frames - 1.0)
            val i = at.toInt()
            val next = min(i + 1, frames - 1)
            (sung[i] + (sung[next] - sung[i]) * (at - i)).toFloat()
        }
    }

    companion object {
        const val WINDOW_SEC = 958 * 1024 / 44_100.0
        const val CURVE_RATE = 44_100 / 1024.0
        const val CURVE_SIZE = 959

        /** Frame i stands for the 25 ms from i x 10 ms on. */
        private const val FRAME_CENTRE = 1.25

        /** The model's 0.5 is the planner's 0.25. */
        internal fun sung(p: Double) = if (p < 0.5) p / 2 else 0.25 + (p - 0.5) * 1.5

        /** Two windows from the song's start and up to three before its end, never overlapping. */
        fun windows(seconds: Double): List<Double> =
            listOf(0.0, WINDOW_SEC).filter { it + WINDOW_SEC <= seconds } +
                (1..3).map { seconds - it * WINDOW_SEC }.filter { it >= 2 * WINDOW_SEC }
    }
}
