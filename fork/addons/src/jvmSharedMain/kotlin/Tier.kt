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
