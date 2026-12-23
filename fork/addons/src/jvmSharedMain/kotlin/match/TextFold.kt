/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.match

import java.text.Normalizer


/**
 * JavaScript's `\s` and `\b`, spelled out. The rulebook's expressions are JavaScript's; Java's and
 * Android's (ICU) disagree with them, and with each other, on what a space or a word edge is.
 */
internal const val WS = """\s\u00a0\u1680\u2000-\u200a\u2028\u2029\u202f\u205f\u3000\ufeff"""
internal const val EDGE = """(?:(?<![A-Za-z0-9_])(?=[A-Za-z0-9_])|(?<=[A-Za-z0-9_])(?![A-Za-z0-9_]))"""

/** Text made comparable: width, case, brackets and accents. */
internal object TextFold {
    private val CJK_OPEN = Regex("[「『【〈《〔［｛]")
    private val CJK_CLOSE = Regex("[」』】〉》〕］｝]")
    private val WORD_SPLIT = Regex("[$WS.·~〜]+")
    private val NOT_ALNUM = Regex("""[^\p{L}\p{N}]""")
    private val CJK_BLOCKS = setOf(
        Character.UnicodeBlock.HIRAGANA,
        Character.UnicodeBlock.KATAKANA,
        Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS,
        Character.UnicodeBlock.HANGUL_SYLLABLES,
    )

    /** NFKC and lower case; `&` is "and"; CJK brackets are `()`. */
    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC)
            .lowercase()
            .replace("&", " and ")
            .replace(CJK_OPEN, "(")
            .replace(CJK_CLOSE, ")")

    /** Latin letters without accents, for comparing only. Other scripts keep their marks: there they are vowels. */
    fun foldLatin(text: String): String = buildString(text.length) {
        text.forEach { c ->
            when {
                c == 'ı' -> append('i')
                c.code < 0x80 || Character.UnicodeScript.of(c.code) != Character.UnicodeScript.LATIN -> append(c)
                else -> Normalizer.normalize(c.toString(), Normalizer.Form.NFD).forEach {
                    if (Character.getType(it) != Character.NON_SPACING_MARK.toInt()) append(it)
                }
            }
        }
    }

    /** The words of [text], letters and digits of any language only. */
    fun words(text: String): List<String> =
        text.split(WORD_SPLIT).map { it.replace(NOT_ALNUM, "") }.filter { it.isNotEmpty() }

    fun hasCjk(text: String): Boolean = text.any { Character.UnicodeBlock.of(it) in CJK_BLOCKS }
}
