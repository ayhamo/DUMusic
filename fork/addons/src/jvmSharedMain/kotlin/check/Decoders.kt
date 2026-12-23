/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
