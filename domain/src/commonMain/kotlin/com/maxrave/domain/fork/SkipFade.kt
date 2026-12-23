/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.manager.DataStoreManager

/** Next and Previous blend into the chosen song, with SimpMusic's own crossfade. */
object SkipFade {
    /** Too little is left of the old song to blend out of, or it has already ended. */
    private const val LEAST_LEFT_MS = 1000L

    /** Automix lines two songs up at a chosen place. A skip happens anywhere, so it gets a plain fade. */
    private const val PLAIN_FADE_MS = 5000

    fun durationMs(configuredMs: Int): Int = if (configuredMs == DataStoreManager.CROSSFADE_DURATION_AUTO) PLAIN_FADE_MS else configuredMs

    fun enoughLeft(
        positionMs: Long,
        lengthMs: Long,
    ): Boolean = lengthMs > 0 && lengthMs - positionMs > LEAST_LEFT_MS
}
