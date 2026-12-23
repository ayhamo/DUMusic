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
package org.simpmusic.fork.subsonic.lyrics

/** Turns places counted in UTF-8 bytes into places in [text], which differ after every accented or non-Latin letter. */
internal class Utf8Offsets(text: String) {
    private val firstChar = ArrayList<Int>(text.length)
    private val lastChar = ArrayList<Int>(text.length)

    init {
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            val chars = Character.charCount(codePoint)
            repeat(utf8Length(codePoint)) {
                firstChar += index
                lastChar += index + chars - 1
            }
            index += chars
        }
    }

    /** Both ends are part of the range. Null when it doesn't lie inside the text. */
    fun charRange(byteStart: Int, byteEnd: Int): IntRange? =
        if (byteStart in 0..byteEnd && byteEnd < firstChar.size) firstChar[byteStart]..lastChar[byteEnd] else null

    private fun utf8Length(codePoint: Int): Int = when {
        codePoint < 0x80 -> 1
        codePoint < 0x800 -> 2
        codePoint < 0x10000 -> 3
        else -> 4
    }
}
