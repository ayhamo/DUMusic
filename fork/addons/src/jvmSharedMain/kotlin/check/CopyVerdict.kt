/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.check

import org.simpmusic.fork.addons.AudioFormat
import org.simpmusic.fork.addons.Tier
import org.simpmusic.fork.addons.pick.Quality
import kotlin.math.abs
import kotlin.math.roundToInt

/** Why a copy is refused. */
data class Refusal(
    val why: String,
    /** The addon gave something else than it said: it is set aside for a while. */
    val wrongFile: Boolean = false,
)

/**
 * What really came, against what was promised. The three wrong files (a lossy one sold as lossless, a
 * video, a cut) are the idea of Stash's AddonStreamCheck (GPL-3.0, © 2026 Rawnald Clark,
 * github.com/rawnaldclark/Stash); no code of it is used.
 *
 * Players can ask again with what their decoder reports: `refusal(copy.format, decoded, …)`.
 */
object CopyVerdict {
    private const val CUT_MAX_SEC = 35
    private const val CUT_PART = 0.5

    /**
     * @param promised what the addon said.
     * @param codec the real codec, or null when not known.
     * @param hasVideo a moving picture, not a cover.
     * @param durationSec the real length, or null when not known.
     */
    fun refusal(promised: AudioFormat, codec: String?, hasVideo: Boolean, durationSec: Double?, songSec: Double?, slackSec: Double): Refusal? {
        val saysLossless = promised.tier == Tier.LOSSLESS || Quality.rank(promised) >= Quality.LOSSLESS && !promised.atmos
        return when {
            hasVideo -> Refusal("a video, not a song", wrongFile = true)
            promised.atmos && codec != null && !isDolby(codec) -> Refusal("said Atmos, is $codec", wrongFile = true)
            !promised.atmos && isDolby(codec) -> Refusal("atmos")
            saysLossless && Quality.isLossyCodec(codec) -> Refusal("said lossless, is $codec", wrongFile = true)
            else -> length(durationSec, songSec, slackSec)
        }
    }

    private fun length(got: Double?, song: Double?, slackSec: Double): Refusal? {
        if (got == null || got <= 0 || song == null || song <= 0 || abs(got - song) <= slackSec) return null
        val cut = got <= CUT_MAX_SEC && got < song * CUT_PART
        return Refusal("${got.roundToInt()} s long, the song is ${song.roundToInt()} s", wrongFile = cut)
    }

    internal fun isDolby(codec: String?): Boolean = codec.orEmpty().lowercase().let { c ->
        listOf("ac-3", "ec-3", "ec+3", "ac-4", "eac3", "ac4", "ac3").any { c.startsWith(it) }
    }
}
