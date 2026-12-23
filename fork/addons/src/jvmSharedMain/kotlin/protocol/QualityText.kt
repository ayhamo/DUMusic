/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
