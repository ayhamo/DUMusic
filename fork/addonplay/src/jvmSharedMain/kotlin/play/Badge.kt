/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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

/** Whether nothing of the recording was left out. */
internal fun AudioFormat.isLossless(): Boolean = badgeOf(this).let { it == QualityBadge.HI_RES || it == QualityBadge.LOSSLESS }

private const val HIGH_KBPS = 256
