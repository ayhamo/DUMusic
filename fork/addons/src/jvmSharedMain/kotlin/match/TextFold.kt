/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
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
    private val THAI_AM = Regex("\u0E4D([\u0E48-\u0E4B]?)\u0E32")
    private val LAO_AM = Regex("\u0ECD([\u0EC8-\u0ECB]?)\u0EB2")
    private val NOT_A_WORD = Regex("""[^\p{L}\p{N}\p{M}]""")

    /** Loose accents, Arabic and Hebrew points, emoji selectors: often left out. Elsewhere a mark is a vowel. */
    private val LOOSE_MARKS = setOf(
        Character.UnicodeScript.INHERITED,
        Character.UnicodeScript.ARABIC,
        Character.UnicodeScript.HEBREW,
        Character.UnicodeScript.CYRILLIC,
    )
    private val MARKS = setOf(Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK).map { it.toInt() }
    private val CJK_BLOCKS = setOf(
        Character.UnicodeBlock.HIRAGANA,
        Character.UnicodeBlock.KATAKANA,
        Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS,
        Character.UnicodeBlock.HANGUL_SYLLABLES,
    )

    /** NFKC and lower case; `&` is "and"; CJK brackets are `()`. */
    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKC)
            // It takes the Thai and the Lao "am" apart, and nothing else would put them together again. Some type
            // the tone mark after its circle.
            .replace(THAI_AM, "$1\u0E33")
            .replace(LAO_AM, "$1\u0EB3")
            .lowercase()
            .replace("&", " and ")
            .replace(CJK_OPEN, "(")
            .replace(CJK_CLOSE, ")")

    /**
     * Latin letters without accents, for comparing only. Other scripts keep their marks: there they are vowels.
     * Hindi is written with and without its dot below, and with either nasal sign.
     */
    fun foldLatin(text: String): String = buildString(text.length) {
        text.forEach { c ->
            when {
                c == 'ı' -> append('i')
                c == '\u093C' -> Unit
                c == '\u0901' -> append('\u0902')
                c.code < 0x80 || Character.UnicodeScript.of(c.code) != Character.UnicodeScript.LATIN -> append(c)
                else -> Normalizer.normalize(c.toString(), Normalizer.Form.NFD).forEach {
                    if (Character.getType(it) != Character.NON_SPACING_MARK.toInt()) append(it)
                }
            }
        }
    }

    /** The words of [text], letters and digits of any language with their vowel signs only. */
    fun words(text: String): List<String> =
        text.split(WORD_SPLIT).map { withoutLooseMarks(it.replace(NOT_A_WORD, "")) }.filter { it.isNotEmpty() }

    private fun withoutLooseMarks(word: String): String = buildString(word.length) {
        var at = 0
        while (at < word.length) {
            val letter = word.codePointAt(at)
            at += Character.charCount(letter)
            if (Character.getType(letter) !in MARKS || Character.UnicodeScript.of(letter) !in LOOSE_MARKS) appendCodePoint(letter)
        }
    }

    fun hasCjk(text: String): Boolean = text.any { Character.UnicodeBlock.of(it) in CJK_BLOCKS }
}
