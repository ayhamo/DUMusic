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

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The picture of the sound the beat model was trained on (Beat This!, torchaudio's MelSpectrogram): 50 frames a second
 * of 128 mel bands, log1p(1000 x). The numbers are the model's, not a matter of taste.
 */
internal object BeatSpectrogram {
    const val RATE = 22_050
    const val HOP = 441
    const val BANDS = 128
    private const val SIZE = 1024
    private const val LOWEST_HZ = 30.0
    private const val HIGHEST_HZ = 11_000.0

    /** The bands of each frame, one frame after the other. Frame f is centred on sample f * [HOP]. */
    fun of(mono: FloatArray): FloatArray {
        if (mono.size <= SIZE / 2 + 1) return FloatArray(0)
        val frames = mono.size / HOP + 1
        val out = FloatArray(frames * BANDS)
        val fft = Fft(SIZE)
        val window = hann(SIZE)
        val re = DoubleArray(SIZE)
        val im = DoubleArray(SIZE)
        val magnitude = DoubleArray(SIZE / 2 + 1)
        val scale = 1 / sqrt(SIZE.toDouble())
        for (f in 0 until frames) {
            val from = f * HOP - SIZE / 2
            for (i in 0 until SIZE) {
                re[i] = mono[reflected(from + i, mono.size)] * window[i]
                im[i] = 0.0
            }
            fft.run(re, im)
            for (k in magnitude.indices) magnitude[k] = hypot(re[k], im[k]) * scale
            for ((b, band) in filters.withIndex()) {
                var sum = 0.0
                for (k in band.weights.indices) sum += magnitude[band.firstBin + k] * band.weights[k]
                out[f * BANDS + b] = ln1p(1000 * max(sum, 1e-10)).toFloat()
            }
        }
        return out
    }

    private class Filter(val firstBin: Int, val weights: DoubleArray)

    /** Triangles of height 1, evenly spaced on the Slaney mel scale. */
    private val filters: List<Filter> by lazy {
        val low = melOf(LOWEST_HZ)
        val high = melOf(HIGHEST_HZ)
        val edges = DoubleArray(BANDS + 2) { hzOf(low + (high - low) * it / (BANDS + 1)) }
        List(BANDS) { b ->
            val (left, centre, right) = edges.slice(b..b + 2)
            val first = max(0, floor(left * SIZE / RATE).toInt())
            val last = min(SIZE / 2, ceil(right * SIZE / RATE).toInt())
            Filter(
                first,
                DoubleArray(last - first + 1) {
                    val hz = (first + it).toDouble() * RATE / SIZE
                    max(0.0, min((hz - left) / (centre - left), (right - hz) / (right - centre)))
                },
            )
        }
    }

    private const val LINEAR_STEP = 200.0 / 3
    private const val LOG_FROM_HZ = 1000.0
    private val LOG_STEP = ln(6.4) / 27

    private fun melOf(hz: Double) = if (hz < LOG_FROM_HZ) hz / LINEAR_STEP else LOG_FROM_HZ / LINEAR_STEP + ln(hz / LOG_FROM_HZ) / LOG_STEP

    private fun hzOf(mel: Double) = if (mel < LOG_FROM_HZ / LINEAR_STEP) mel * LINEAR_STEP else LOG_FROM_HZ * exp(LOG_STEP * (mel - LOG_FROM_HZ / LINEAR_STEP))
}
