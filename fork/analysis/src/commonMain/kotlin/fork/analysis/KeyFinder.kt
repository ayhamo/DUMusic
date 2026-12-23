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

import fork.automix.plan.ForkV2Analysis
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The song's key, step by step as Essentia's KeyExtractor finds it with its default settings (profile "bgate"; the
 * method of github.com/MTG/essentia, written anew): the notes of each frame's strongest whitened peaks, added up over
 * the song and compared with a major and a minor profile at every root.
 *
 * Takes the whole song through [push], mono at [RATE].
 */
internal class KeyFinder {
    private val fft = Fft(SIZE)
    private val window = DoubleArray(SIZE) { 0.5 - 0.5 * cos(2 * PI * it / (SIZE - 1)) }.also { w ->
        val sum = w.sum()
        for (i in w.indices) w[i] *= 2 / sum
    }
    private val frame = DoubleArray(SIZE)
    private var filled = SIZE / 2 // the first frame is centred on the song's first sample
    private val re = DoubleArray(SIZE)
    private val im = DoubleArray(SIZE)
    private val magnitude = DoubleArray(SIZE / 2 + 1)
    private val notes = DoubleArray(12)

    fun push(sample: Float) {
        frame[filled++] = sample.toDouble()
        if (filled == SIZE) measure()
    }

    /** Writes the key's fields into [into]; nothing for a silent song. */
    fun finish(into: ForkV2Analysis) {
        if (filled > 0) {
            frame.fill(0.0, filled)
            measure()
        }
        val top = notes.max()
        if (top <= 0) return
        val profile = DoubleArray(12) { (notes[it] / top).let { v -> if (v < 0.2) 0.0 else v } }
        val (majorRoot, major) = bestRoot(profile, MAJOR)
        val (minorRoot, minor) = bestRoot(profile, MINOR)
        val isMajor = major > minor
        val root = if (isMajor) majorRoot else minorRoot
        into.keyName = "${ROOTS[root]} ${if (isMajor) "major" else "minor"}"
        into.camelotLetter = if (isMajor) 'B' else 'A'
        // a fifth up is one step on the wheel; A major is 11B, A minor 8A
        into.camelotNum = ((if (isMajor) 11 else 8) + 7 * root - 1).mod(12) + 1
        into.keyConfidence = max(0.0, max(major, minor))
    }

    private fun measure() {
        filled = 0
        for (i in 0 until SIZE) {
            re[i] = frame[i] * window[i]
            im[i] = 0.0
        }
        fft.run(re, im)
        for (k in magnitude.indices) magnitude[k] = hypot(re[k], im[k])
        val peaks = peaks()
        if (peaks.isEmpty()) return
        val envelope = envelope()
        for (p in peaks) addNotes(p.hz, whitened(p, envelope))
    }

    private class Peak(val hz: Double, val height: Double)

    private fun peaks(): List<Peak> {
        val out = ArrayList<Peak>()
        var k = max(1, ceil(LOWEST_HZ / BIN_HZ).toInt())
        while (k < magnitude.size - 1) {
            val height = magnitude[k]
            var end = k
            while (end + 1 < magnitude.size - 1 && magnitude[end + 1] == height) end++
            if (height > QUIETEST && magnitude[k - 1] < height && magnitude[end + 1] < height) {
                val left = magnitude[k - 1]
                val right = magnitude[end + 1]
                val shift = if (end > k) (end - k) / 2.0 else (left - right) / 2 / (left - 2 * height + right)
                val hz = (k + shift) * BIN_HZ
                if (hz > HIGHEST_HZ) break
                out += Peak(hz, if (end > k) height else height - (left - right) * shift / 4)
            }
            k = end + 1
        }
        return out.sortedByDescending { it.height }.take(MOST_PEAKS)
    }

    /** The spectrum's own outline in dB, a point every 100 Hz. */
    private fun envelope(): DoubleArray {
        val points = DoubleArray(ENVELOPE_POINTS)
        val scale = (magnitude.size - 1) / (RATE / 2.0)
        for (p in points.indices) {
            val hz = p * 100.0
            val from = ((hz - max(50.0, hz * 0.34)) * scale + 0.5).toInt().coerceIn(0, magnitude.size - 1)
            val to = ((hz + max(50.0, hz * 0.58)) * scale + 0.5).toInt().coerceIn(from + 1, magnitude.size)
            val centre = (from + to) / 2.0
            var sum = 0.0
            var weights = 0.0
            for (k in from until to) {
                val energy = magnitude[k] * magnitude[k]
                val weight = (1 - abs(k - centre) / (to - centre)).pow(4) * energy
                sum += energy * weight
                weights += weight
            }
            points[p] = if (weights > 0) sum / weights else 0.0
        }
        points[points.size - 1] = points[points.size - 2]
        for (p in points.indices) points[p] = 2 * decibel(sqrt(points[p]))
        return points
    }

    private fun whitened(peak: Peak, envelope: DoubleArray): Double {
        val own = 2 * decibel(peak.height)
        val at = min(envelope.size - 2, (peak.hz / 100).toInt())
        val around = envelope[at] + (peak.hz / 100 - at) * (envelope[at + 1] - envelope[at])
        val db =
            when {
                own > around -> 0.0
                own > around - 30 -> own - around
                else -> -200.0
            }
        return 10.0.pow((db - 20 * peak.hz / 4000) / 20)
    }

    /** A peak counts for its own note and for the ones it may be the third or fifth overtone of. */
    private fun addNotes(hz: Double, height: Double) {
        val pitch = 12 * log2(hz / 440)
        for ((below, weight) in OVERTONES) {
            val note = pitch - below
            for (n in ceil(note - 0.5).toInt()..floor(note + 0.5).toInt()) {
                notes[n.mod(12)] += cos(PI * abs(note - n)) * height * height * weight * weight
            }
        }
    }

    private fun bestRoot(profile: DoubleArray, key: DoubleArray): Pair<Int, Double> {
        val x = centred(profile)
        val y = centred(key)
        val size = sqrt(x.sumOf { it * it } * y.sumOf { it * it })
        if (size == 0.0) return 0 to 0.0
        val fits = DoubleArray(12) { root -> (0 until 12).sumOf { x[it] * y[(it - root).mod(12)] } / size }
        val best = fits.indices.maxBy { fits[it] }
        return best to fits[best]
    }

    private fun centred(v: DoubleArray): DoubleArray = v.average().let { mean -> DoubleArray(12) { v[it] - mean } }

    private fun decibel(x: Double) = if (x < 1e-10) -100.0 else 10 * log10(x)

    companion object {
        const val RATE = 44_100
        private const val SIZE = 4096
        private const val BIN_HZ = RATE.toDouble() / SIZE
        private const val LOWEST_HZ = 25.0
        private const val HIGHEST_HZ = 3500.0
        private const val QUIETEST = 1e-4
        private const val MOST_PEAKS = 60
        private const val ENVELOPE_POINTS = 43
        private val ROOTS = listOf("A", "Bb", "B", "C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab")
        private val MAJOR = doubleArrayOf(1.0, 0.0, 0.42, 0.0, 0.53, 0.37, 0.0, 0.77, 0.0, 0.38, 0.21, 0.30)
        private val MINOR = doubleArrayOf(1.0, 0.0, 0.36, 0.39, 0.0, 0.38, 0.0, 0.74, 0.27, 0.0, 0.42, 0.23)

        /** Semitones above the note, and how much it counts: the note itself, its third and its fifth overtone. */
        private val OVERTONES =
            listOf(
                0.0 to 3.0,
                12 * log2(3.0) - 12 to 1.0,
                12 * log2(5.0) - 24 to 1 / max(1.0, log2(5.0) / 2),
            )
    }
}
