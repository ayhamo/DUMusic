/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Next and Previous blend into the chosen song, with SimpMusic's own crossfade. */
object SkipFade {
    /** Too little is left of the old song to blend out of, or it has already ended. */
    private const val LEAST_LEFT_MS = 1000L

    /** Automix lines two songs up at a chosen place. A skip happens anywhere, so it gets a plain fade. */
    private const val PLAIN_FADE_MS = 5000

    private const val MOST_LOADING_MS = 4000L
    private const val LOOK_AGAIN_MS = 50L

    fun durationMs(configuredMs: Int): Int = if (configuredMs == DataStoreManager.CROSSFADE_DURATION_AUTO) PLAIN_FADE_MS else configuredMs

    /** Waits while the chosen song is [loading]. False when it takes longer than [mostMs]: then the skip is a plain one. */
    suspend fun loads(
        mostMs: Long = MOST_LOADING_MS,
        loading: () -> Boolean,
    ): Boolean = withTimeoutOrNull(mostMs) { while (loading()) delay(LOOK_AGAIN_MS) } != null

    /** How long a blend of [durationMs] can still be once the chosen song has loaded. */
    fun fits(
        durationMs: Int,
        positionMs: Long,
        lengthMs: Long,
        speed: Float,
    ): Int = if (lengthMs <= 0) durationMs else ((lengthMs - positionMs) / speed).toLong().coerceIn(LEAST_LEFT_MS, maxOf(LEAST_LEFT_MS, durationMs.toLong())).toInt()

    fun enoughLeft(
        positionMs: Long,
        lengthMs: Long,
    ): Boolean = lengthMs > 0 && lengthMs - positionMs > LEAST_LEFT_MS
}
