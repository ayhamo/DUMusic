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
package org.simpmusic.fork.addons.pick

import org.simpmusic.fork.addons.AudioFormat
import org.simpmusic.fork.addons.Tier

/** How copies compare, and when one is worth replacing YouTube's (rulebook §8.2). */
object Quality {
    const val LOSSY = 0
    const val LOSSLESS = 1

    /** Over 16-bit or over 48 kHz, or an Atmos mix that was asked for. */
    const val HI_RES = 2

    private const val OVER_YOUTUBE_KBPS = 96
    /** YouTube's usual Opus (itag 251), when what it plays isn't known. */
    private const val YOUTUBE_KBPS = 160

    private val LOSSLESS_CODEC = Regex("flac|alac|wav|pcm|aiff?", RegexOption.IGNORE_CASE)
    private val LOSSY_CODEC = Regex("mp3|mpeg|aac|mp4a|opus|vorbis|ogg|ac-?[34]|ec-?3", RegexOption.IGNORE_CASE)

    internal fun isLosslessCodec(codec: String?) = codec != null && LOSSLESS_CODEC.containsMatchIn(codec)

    internal fun isLossyCodec(codec: String?) = codec != null && !isLosslessCodec(codec) && LOSSY_CODEC.containsMatchIn(codec)

    fun rank(format: AudioFormat): Int = when {
        format.atmos -> HI_RES
        !isLosslessCodec(format.codec) && !(format.tier == Tier.LOSSLESS && !isLossyCodec(format.codec)) -> LOSSY
        (format.bitDepth ?: 0) > 16 || (format.sampleRate ?: 0) > 48_000 -> HI_RES
        else -> LOSSLESS
    }

    /**
     * Why [format] isn't worth replacing YouTube's audio, or null when it is.
     *
     * @param youtubeKbps what YouTube plays now, or null or 0 when not known.
     */
    fun floorRefusal(format: AudioFormat, youtubeKbps: Int?): String? {
        if (rank(format) >= LOSSLESS) return null
        val youtube = youtubeKbps?.takeIf { it > 0 } ?: YOUTUBE_KBPS
        val kbps = format.kbps?.takeIf { it > 0 } ?: return "lossy, bitrate unknown"
        return if (kbps >= youtube + OVER_YOUTUBE_KBPS) null else "lossy $kbps kbps, not $OVER_YOUTUBE_KBPS kbps over YouTube's $youtube"
    }

    /** What to ask for once a copy plays that is below what was wanted. */
    data class Upgrade(
        /** Ask only the addons ranked above the one that plays. */
        val aboveOnly: Boolean,
        /** Take nothing under this rank. */
        val minRank: Int,
    )

    /**
     * The one more pass after a copy starts, or null for none.
     *
     * @param fromCache the copy won because the app had kept its file, not because it was best.
     */
    fun upgradeWanted(playing: AudioFormat, asked: Tier, fromCache: Boolean): Upgrade? {
        val has = rank(playing)
        val wants = when (asked) {
            Tier.LOSSLESS, Tier.HIRES -> HI_RES
            Tier.CD -> LOSSLESS
            else -> LOSSY
        }
        return when {
            has >= wants -> null
            fromCache -> Upgrade(aboveOnly = true, minRank = has + 1)
            has == LOSSY -> Upgrade(aboveOnly = false, minRank = LOSSLESS)
            else -> null
        }
    }
}
