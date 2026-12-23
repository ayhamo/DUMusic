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

/** The numbers addons write into free text: "FLAC 24-bit 192 kHz", "MP3 256 kbps" (rulebook §4). */
internal object QualityText {
    private val KHZ = Regex("([0-9.]+) *kHz", RegexOption.IGNORE_CASE)
    private val BITS = Regex("([0-9]{1,2}) *-?bit", RegexOption.IGNORE_CASE)
    private val KBPS = Regex("([0-9]{2,4}) *kbps", RegexOption.IGNORE_CASE)

    fun kbps(text: String): Int? = KBPS.find(text)?.groupValues?.get(1)?.toIntOrNull()

    fun bitDepth(text: String): Int? = BITS.find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 8..32 }

    fun sampleRate(text: String): Int? =
        KHZ.find(text)?.groupValues?.get(1)?.toDoubleOrNull()?.let { (it * 1000).toInt() }?.takeIf { it > 0 }
}
