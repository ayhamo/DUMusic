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

/**
 * Even loudness: how far one song is turned down so all songs play at one level.
 *
 * YouTube's `loudnessDb` says how much louder (or quieter) than its own reference a song is. A quiet
 * song is left alone: raising it could push its peaks past full scale.
 */
object ForkLoudness {
    /** No song is this much too loud; a larger figure is a mistake in the data. */
    const val MAX_CUT_DB = 15f

    /** The song's gain in dB, 0 or below. 0 when its loudness is unknown. */
    fun gainDb(loudnessDb: Float?): Float {
        if (loudnessDb == null || !loudnessDb.isFinite() || loudnessDb <= 0f) return 0f
        return -minOf(loudnessDb, MAX_CUT_DB)
    }
}
