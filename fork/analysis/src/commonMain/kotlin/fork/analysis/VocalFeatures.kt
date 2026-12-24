/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow

/**
 * What the singing model reads: Kaldi's fbank, 80 mel bands from 25 ms every 10 ms, evened out with the model's own
 * mean and scale (the rulebook's "The singing model").
 */
internal object VocalFeatures {
    const val RATE = 16_000
    const val BANDS = 80
    const val HOP = 160
    private const val LENGTH = 400
    private const val SIZE = 512
    private const val LOWEST_HZ = 20.0
    private const val PRE_EMPHASIS = 0.97
    private const val FLOOR = 1.1920929e-07

    /** Whole frames only. */
    fun frames(samples: Int) = if (samples < LENGTH) 0 else 1 + (samples - LENGTH) / HOP

    /** [mono] at [RATE], -1 to 1; frame after frame of [BANDS] values. */
    fun of(mono: FloatArray): FloatArray {
        val frames = frames(mono.size)
        val out = FloatArray(frames * BANDS)
        val fft = Fft(SIZE)
        val re = DoubleArray(SIZE)
        val im = DoubleArray(SIZE)
        val power = DoubleArray(SIZE / 2)
        for (f in 0 until frames) {
            var mean = 0.0
            for (i in 0 until LENGTH) mean += mono[f * HOP + i]
            mean /= LENGTH
            for (i in 0 until LENGTH) re[i] = (mono[f * HOP + i] - mean) * FULL_SCALE
            for (i in LENGTH - 1 downTo 1) re[i] = (re[i] - PRE_EMPHASIS * re[i - 1]) * window[i]
            re[0] = re[0] * (1 - PRE_EMPHASIS) * window[0]
            re.fill(0.0, LENGTH)
            im.fill(0.0)
            fft.run(re, im)
            for (k in power.indices) power[k] = re[k] * re[k] + im[k] * im[k]
            for (b in 0 until BANDS) {
                val band = bands[b]
                var sum = 0.0
                for (i in band.weights.indices) sum += band.weights[i] * power[band.from + i]
                out[f * BANDS + b] = ((ln(max(sum, FLOOR)) - MEAN[b]) * SCALE[b]).toFloat()
            }
        }
        return out
    }

    private const val FULL_SCALE = 32_768.0

    private val window = DoubleArray(LENGTH) { (0.5 - 0.5 * cos(2 * PI * it / (LENGTH - 1))).pow(0.85) }

    private class Band(val from: Int, val weights: DoubleArray)

    private val bands: List<Band> = run {
        fun mel(hz: Double) = 1127 * ln(1 + hz / 700)
        val low = mel(LOWEST_HZ)
        val step = (mel(RATE / 2.0) - low) / (BANDS + 1)
        List(BANDS) { b ->
            val left = low + b * step
            val inside = (0 until SIZE / 2).filter { mel(it * RATE.toDouble() / SIZE).let { m -> m > left && m < left + 2 * step } }
            Band(inside.first(), DoubleArray(inside.size) { i ->
                val m = mel(inside[i] * RATE.toDouble() / SIZE)
                if (m <= left + step) (m - left) / step else (left + 2 * step - m) / step
            })
        }
    }

    private val MEAN = doubleArrayOf(
        10.422951749, 10.862097412, 11.764544378, 12.490164702, 13.259830083, 13.895943832, 14.364940239,
        14.593948347, 14.749723602, 14.668315348, 14.730796723, 14.775052459, 14.989051982, 15.178004933,
        15.253520315, 15.328637049, 15.334018589, 15.288641702, 15.427661689, 15.246266156, 15.092573799,
        15.290421941, 15.075750087, 15.186772873, 15.088673242, 15.170797396, 15.070178088, 15.15079534,
        15.108532832, 15.11534508, 15.141279988, 15.13183236, 15.145195869, 15.191518927, 15.235478667,
        15.306369753, 15.373021477, 15.416394626, 15.459857436, 15.391432732, 15.463576242, 15.399661213,
        15.462907918, 15.44162912, 15.484969525, 15.552401775, 15.638091926, 15.705489346, 15.767008853,
        15.855123781, 15.867269783, 15.891537409, 15.92314483, 15.978382613, 16.014801668, 16.04867494,
        16.082029915, 16.096800754, 16.093736693, 16.072479195, 16.075509665, 16.022270876, 15.976762102,
        15.897864548, 15.812741644, 15.711205109, 15.604198886, 15.553519438, 15.510252752, 15.460023817,
        15.415684363, 15.376027646, 15.32834898, 15.295370796, 15.185470195, 15.017044976, 14.90508003,
        14.623806569, 14.138093814, 13.313870348,
    )

    private val SCALE = doubleArrayOf(
        0.249498088, 0.235632352, 0.231451525, 0.233223393, 0.231826603, 0.228533569, 0.224348698, 0.218989205,
        0.218324381, 0.220825928, 0.222967356, 0.222884163, 0.222348107, 0.221006425, 0.219942023, 0.22005444,
        0.220700921, 0.221508097, 0.222366673, 0.223052918, 0.223353416, 0.224389057, 0.225477016, 0.226900756,
        0.228230232, 0.229314721, 0.230467281, 0.230835534, 0.231433827, 0.232206594, 0.23257989, 0.233619701,
        0.234372406, 0.235082525, 0.23578079, 0.235892002, 0.236020978, 0.236637995, 0.237498764, 0.237984518,
        0.238993778, 0.239748153, 0.240308359, 0.240976936, 0.241432489, 0.241354657, 0.24079938, 0.240474054,
        0.239955251, 0.239522877, 0.239480889, 0.239365091, 0.239293391, 0.239021993, 0.238578733, 0.238147016,
        0.238046211, 0.238241938, 0.238600955, 0.239154065, 0.239225407, 0.23938308, 0.239733602, 0.239605615,
        0.240285027, 0.240618132, 0.240679299, 0.240962019, 0.240436055, 0.240215267, 0.239725143, 0.238719981,
        0.237441313, 0.236195092, 0.233372815, 0.226802327, 0.225775026, 0.225038472, 0.226311374, 0.228994934,
    )
}
