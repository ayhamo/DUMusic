/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay.play

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max

/**
 * A fixed gain that never lets a raised sound clip: the moment a peak would pass [CEILING] the gain drops to meet it
 * and comes back slowly. A cut goes straight through.
 */
class Leveler(private val gain: Float, sampleRate: Int, private val channels: Int) {
    private val back = 1f - exp(-1f / (RELEASE_SEC * sampleRate))
    private var hold = 1f

    /** @param samples interleaved, changed in place. */
    fun apply(samples: FloatArray, count: Int) {
        if (gain <= 1f) {
            for (i in 0 until count) samples[i] *= gain
            return
        }
        for (at in 0 until count - channels + 1 step channels) {
            var peak = 0f
            for (c in 0 until channels) peak = max(peak, abs(samples[at + c]))
            hold += (1f - hold) * back
            val loud = peak * gain
            if (loud * hold > CEILING) hold = CEILING / loud
            for (c in 0 until channels) samples[at + c] *= gain * hold
        }
    }

    private companion object {
        const val CEILING = 0.98f
        const val RELEASE_SEC = 0.1f
    }
}
