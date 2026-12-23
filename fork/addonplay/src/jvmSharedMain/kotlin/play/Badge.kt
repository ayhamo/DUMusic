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
package org.simpmusic.fork.addonplay.play

import com.maxrave.domain.fork.addons.QualityBadge
import org.simpmusic.fork.addons.AudioFormat
import org.simpmusic.fork.addons.pick.Quality

/** Null for a copy that is none of them; the floor for lossy copies makes that rare. */
internal fun badgeOf(format: AudioFormat): QualityBadge? = when {
    format.atmos -> QualityBadge.ATMOS
    Quality.rank(format) == Quality.HI_RES -> QualityBadge.HI_RES
    Quality.rank(format) == Quality.LOSSLESS -> QualityBadge.LOSSLESS
    (format.kbps ?: 0) >= HIGH_KBPS -> QualityBadge.HIGH
    else -> null
}

private const val HIGH_KBPS = 256
