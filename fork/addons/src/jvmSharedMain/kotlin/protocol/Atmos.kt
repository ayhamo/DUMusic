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
package org.simpmusic.fork.addons.protocol

/** How addons spell a Dolby Atmos mix, on rows and stream answers alike (rulebook §3, §3a). */
internal object Atmos {
    private val WORDS = Regex("atmos|dolby|eac3[_-]?joc|ec-?3", RegexOption.IGNORE_CASE)
    private val BARE_CODEC = Regex("eac3|ec-?3|ac-?4", RegexOption.IGNORE_CASE)

    fun isNamedIn(texts: List<String>): Boolean = texts.any { WORDS.containsMatchIn(it) }

    /** A codec that alone means Atmos, in the answer to an Atmos row. */
    fun isAtmosCodec(codec: String): Boolean = BARE_CODEC.matches(codec.trim())
}
