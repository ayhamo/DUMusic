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

/** What this device can play. Android answers from `MediaCodecList`; mpv on the PC plays everything but Atmos. */
fun interface Decoders {
    /** @param mime an Android audio type, such as `audio/flac`, `audio/alac` or `audio/eac3-joc`. */
    fun canPlay(mime: String): Boolean

    companion object {
        const val ATMOS_E_AC_3 = "audio/eac3-joc"
        const val ATMOS_AC_4 = "audio/ac4"
        const val NONE_HERE = "no decoder on this device"

        /** Every ordinary format, and no Atmos. */
        val STEREO_ONLY = Decoders { it != ATMOS_E_AC_3 && it != ATMOS_AC_4 }

        internal fun Decoders.anyAtmos() = canPlay(ATMOS_E_AC_3) || canPlay(ATMOS_AC_4)

        internal fun Decoders.playsAtmos(codec: String?): Boolean {
            val name = codec.orEmpty().lowercase()
            return when {
                "ac4" in name || "ac-4" in name -> canPlay(ATMOS_AC_4)
                "eac3" in name || "ec-3" in name || "ec3" in name -> canPlay(ATMOS_E_AC_3)
                else -> anyAtmos()
            }
        }

        /** A codec with no known type is given the benefit of the doubt. */
        internal fun Decoders.playsStereo(codec: String?): Boolean {
            val mime = when (codec) {
                "flac" -> "audio/flac"
                "alac" -> "audio/alac"
                "mp3" -> "audio/mpeg"
                "aac" -> "audio/mp4a-latm"
                "opus" -> "audio/opus"
                "vorbis" -> "audio/vorbis"
                else -> return true
            }
            return canPlay(mime)
        }
    }
}
