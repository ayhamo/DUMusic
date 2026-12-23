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

import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.fit.WindowFit
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max

/**
 * Places a Dolby Atmos copy on YouTube's clock (rulebook §3a). It is another mix, so it is not compared with YouTube's
 * sound as a whole: a stereo copy that fits says about where it lies, and four places in the song say exactly where.
 */
internal class MixPlace(private val reader: SoundReader) {
    class Place(val offsetSec: Double, val gainDb: Double)

    /** @param nearSec the offset of the stereo copy. Null: the file or YouTube's sound couldn't be read. */
    suspend fun find(videoId: String, copy: AddonCopy, lengthSec: Double, nearSec: Double): Place? {
        val found = ArrayList<Double>()
        var theirs = 0.0
        var ours = 0.0
        for (part in PARTS) {
            val at = max(0.0, lengthSec * part - WINDOW_SEC / 2)
            val mix = reader.copy(copy, at, WINDOW_SEC)?.mono ?: return null
            val from = max(0.0, at - nearSec - SPARE_SEC)
            val youtube = reader.youtube(videoId, from, WINDOW_SEC + 2 * SPARE_SEC)?.mono ?: return null
            WindowFit.near(youtube, from, mix, at, nearSec)?.let(found::add)
            theirs += power(youtube)
            ours += power(mix)
        }
        val middle = found.sorted().let { if (it.isEmpty()) nearSec else (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }
        val agree = found.size == PARTS.size && found.all { abs(it - middle) <= SAME_SEC }
        val gain = if (ours > 0 && theirs > 0) 10 * log10(theirs / ours) else 0.0
        return Place(if (agree) middle else nearSec, gain.coerceAtMost(MAX_BOOST_DB))
    }

    private fun power(sound: FloatArray) = if (sound.isEmpty()) 0.0 else sound.sumOf { it.toDouble() * it } / sound.size

    private companion object {
        val PARTS = listOf(0.2, 0.4, 0.6, 0.8)
        const val WINDOW_SEC = 20.0
        const val SPARE_SEC = 1.0
        const val SAME_SEC = 0.0025

        /** Atmos mixes are mastered far quieter; the limiter in the player keeps the peaks. */
        const val MAX_BOOST_DB = 14.0
    }
}
