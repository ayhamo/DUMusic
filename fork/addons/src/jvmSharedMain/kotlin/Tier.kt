/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons

/** The quality asked of an addon. [LOSSLESS] is the best it has. */
enum class Tier {
    LOSSLESS, HIRES, CD, HIGH, LOW;

    companion object {
        private val LOSSLESS_TEXT = Regex("flac|alac|wav|hi[ _-]?res|(16|24)[ -]?bit|lossless")
        private val LOW_TEXT = Regex("(?<![a-z0-9_])low(?![a-z0-9_])|128|96|64")
        private val HIGH_TEXT = Regex("320|mp3|aac|opus|high")

        /** The tier a format text names ([LOSSLESS], [HIGH] or [LOW]), or null (rulebook §3). */
        fun of(text: String): Tier? {
            val t = text.lowercase()
            return when {
                LOSSLESS_TEXT.containsMatchIn(t) -> LOSSLESS
                LOW_TEXT.containsMatchIn(t) -> LOW
                HIGH_TEXT.containsMatchIn(t) -> HIGH
                else -> null
            }
        }
    }
}
