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
package org.simpmusic.fork.addons.check

import org.simpmusic.fork.addons.Tier
import kotlin.math.roundToInt

/** Whether a file is big enough to hold the whole song (rulebook §7, "Preview check"). */
internal object SizeCheck {
    private const val LOSSLESS_KBPS = 200
    private const val LOSSY_KBPS = 64
    private val TOTAL = Regex("/([0-9]+)[ \\t]*$")

    /** The size of the whole file: Content-Range's total, or a full answer's length. A 206's own length is the part's. */
    fun totalBytes(status: Int?, contentRange: String?, contentLength: String?): Long? =
        (TOTAL.find(contentRange.orEmpty())?.groupValues?.get(1) ?: contentLength?.trim()?.takeIf { status == 200 })
            ?.toLongOrNull()?.takeIf { it > 0 }

    /** Why it is a cut, or null. What can't be measured isn't refused. */
    fun refusal(totalBytes: Long?, tier: Tier?, kbps: Int?, songSec: Double?, slackSec: Double): String? {
        if (totalBytes == null || songSec == null || songSec <= 0) return null
        val floor = if (tier == Tier.LOSSLESS) LOSSLESS_KBPS else minOf(kbps ?: LOSSY_KBPS, LOSSY_KBPS)
        val holdsSec = totalBytes * 8.0 / (floor * 1000)
        return if (holdsSec < songSec - slackSec) "file holds at most ${holdsSec.roundToInt()} s" else null
    }
}
