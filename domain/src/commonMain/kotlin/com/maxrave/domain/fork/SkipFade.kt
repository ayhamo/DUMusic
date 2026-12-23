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
