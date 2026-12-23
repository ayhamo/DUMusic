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

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** An in-place radix-2 transform of one fixed [size] (a power of two), its tables made once. */
internal class Fft(val size: Int) {
    private val swap = IntArray(size)
    private val cosine = DoubleArray(size / 2) { cos(2 * PI * it / size) }
    private val sine = DoubleArray(size / 2) { -sin(2 * PI * it / size) }

    init {
        require(size > 1 && size and (size - 1) == 0) { "$size is no power of two" }
        val bits = size.countTrailingZeroBits()
        for (i in 0 until size) swap[i] = (swap[i shr 1] shr 1) or ((i and 1) shl (bits - 1))
    }

    fun run(re: DoubleArray, im: DoubleArray) {
        for (i in 0 until size) {
            val j = swap[i]
            if (i < j) {
                val r = re[i]; re[i] = re[j]; re[j] = r
                val m = im[i]; im[i] = im[j]; im[j] = m
            }
        }
        var length = 2
        while (length <= size) {
            val half = length / 2
            val stride = size / length
            var start = 0
            while (start < size) {
                var k = 0
                for (a in start until start + half) {
                    val b = a + half
                    val r = re[b] * cosine[k] - im[b] * sine[k]
                    val m = re[b] * sine[k] + im[b] * cosine[k]
                    re[b] = re[a] - r
                    im[b] = im[a] - m
                    re[a] += r
                    im[a] += m
                    k += stride
                }
                start += length
            }
            length *= 2
        }
    }
}

/** The index of a reflected edge: ... 2 1 | 0 1 2 ... n-1 | n-2 n-3 ... */
internal fun reflected(i: Int, n: Int): Int =
    when {
        i < 0 -> -i
        i >= n -> 2 * n - 2 - i
        else -> i
    }

/** A periodic Hann window, as torch.hann_window makes it. */
internal fun hann(size: Int) = DoubleArray(size) { 0.5 - 0.5 * cos(2 * PI * it / size) }
