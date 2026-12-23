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

import kotlin.math.hypot

/** What the vocal model reads (Open-Unmix, torch.stft): both channels' magnitudes, 4096 samples every 1024. */
internal object VocalSpectrogram {
    const val RATE = 44_100
    const val HOP = 1024
    const val SIZE = 4096
    const val BINS = SIZE / 2 + 1

    fun frames(samples: Int) = samples / HOP + 1

    /** Calls [put] with (channel, bin, frame, magnitude) for interleaved [stereo]. Both channels share one transform. */
    inline fun of(stereo: FloatArray, put: (channel: Int, bin: Int, frame: Int, value: Float) -> Unit) {
        val samples = stereo.size / 2
        val fft = Fft(SIZE)
        val window = hann(SIZE)
        val re = DoubleArray(SIZE)
        val im = DoubleArray(SIZE)
        for (f in 0 until frames(samples)) {
            val from = f * HOP - SIZE / 2
            for (i in 0 until SIZE) {
                val at = 2 * reflected(from + i, samples)
                re[i] = stereo[at] * window[i]
                im[i] = stereo[at + 1] * window[i]
            }
            fft.run(re, im)
            for (k in 0 until BINS) {
                // left is the transform's even part, right its odd part
                val n = (SIZE - k) % SIZE
                put(0, k, f, (hypot(re[k] + re[n], im[k] - im[n]) / 2).toFloat())
                put(1, k, f, (hypot(im[k] + im[n], re[n] - re[k]) / 2).toFloat())
            }
        }
    }
}
