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

import fork.automix.plan.ForkV2Analysis.BeatSide
import fork.automix.plan.ForkV2Analysis.VocalWindow
import kotlin.math.ceil
import kotlin.math.min

/** Beat This! (CPJKU, ISMIR 2024): how likely each of [frames] frames is a beat, and a bar's first beat. */
interface BeatModel {
    class Curves(val beat: FloatArray, val bar: FloatArray)

    fun run(bands: FloatArray, frames: Int): Curves
}

/** Open-Unmix's vocals model (Inria, SigSep): the vocals' part of each magnitude of a window of [VocalSinger.FRAMES]. */
interface VocalModel {
    /**
     * [fill] writes the mix's magnitudes and [read] gets them with the vocals' ones, at index
     * (channel * bins + bin) * [VocalSinger.FRAMES] + frame.
     */
    fun run(fill: (put: (Int, Float) -> Unit) -> Unit, read: (mix: (Int) -> Float, vocals: (Int) -> Float) -> Unit)
}

/** Runs the beat model over a stretch of a song, half a minute at a time as it was trained. */
internal class BeatFinder(private val model: BeatModel) {
    fun beats(song: SongAudio, from: Double, to: Double, wanted: StillWanted): BeatSide? {
        val samples = Numbers()
        val start = song.mono(BeatSpectrogram.RATE, from, to, wanted) { samples += it.toDouble() }
        val bands = BeatSpectrogram.of(FloatArray(samples.size) { samples[it].toFloat() })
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
        val stereo = song.stereo(VocalSpectrogram.RATE, from, from + WINDOW_SEC)
        val frames = VocalSpectrogram.frames(stereo.size / 2)
        val share = FloatArray(frames)
        model.run(
            fill = { put -> VocalSpectrogram.of(stereo) { c, bin, f, v -> put((c * VocalSpectrogram.BINS + bin) * FRAMES + f, v) } },
            read = { mix, vocals ->
                for (f in 0 until frames) {
                    var sum = 0.0
                    var count = 0
                    for (c in 0..1) for (bin in LOWEST..HIGHEST) {
                        val i = (c * VocalSpectrogram.BINS + bin) * FRAMES + f
                        val whole = mix(i)
                        val part = vocals(i)
                        if (whole <= 1e-6f || part.isNaN()) continue
                        sum += (part / whole).coerceIn(0f, 1f)
                        count++
                    }
                    share[f] = if (count > 0) (sum / count).toFloat() else 0f
                }
            },
        )
        return VocalWindow().apply {
            startSec = from
            fps = VocalSpectrogram.RATE.toDouble() / VocalSpectrogram.HOP
            curve = share
        }
    }

    companion object {
        /** The model's fixed input length. */
        const val FRAMES = 960
        const val WINDOW_SEC = 958 * 1024 / 44_100.0
        private const val LOWEST = 200 * VocalSpectrogram.SIZE / VocalSpectrogram.RATE
        private val HIGHEST = ceil(4000.0 * VocalSpectrogram.SIZE / VocalSpectrogram.RATE).toInt()

        /** Two windows from the song's start and up to three before its end, never overlapping. */
        fun windows(seconds: Double): List<Double> =
            listOf(0.0, WINDOW_SEC).filter { it + WINDOW_SEC <= seconds } +
                (1..3).map { seconds - it * WINDOW_SEC }.filter { it >= 2 * WINDOW_SEC }
    }
}
