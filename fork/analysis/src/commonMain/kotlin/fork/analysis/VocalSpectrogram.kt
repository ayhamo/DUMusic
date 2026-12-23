/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
