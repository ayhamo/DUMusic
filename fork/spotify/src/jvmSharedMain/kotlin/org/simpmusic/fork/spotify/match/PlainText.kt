/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.match

import java.text.Normalizer
import java.util.Locale

/**
 * Text as it is compared: lower case, no punctuation, one space between words, Latin letters without accents.
 *
 * Accents stay in other scripts, where they tell words apart (Hindi's vowel signs). Punctuation leaves no gap, so
 * "AC/DC" is "acdc" and "Don't" is "dont".
 */
internal fun plainText(text: String): String {
    val decomposed = Normalizer.normalize(unified(text), Normalizer.Form.NFD)
    val out = StringBuilder(decomposed.length)
    var gap = false
    var latin = false
    var at = 0
    while (at < decomposed.length) {
        val letter = decomposed.codePointAt(at)
        at += Character.charCount(letter)
        val accent = Character.getType(letter) == Character.NON_SPACING_MARK.toInt()
        when {
            accent && latin -> Unit
            accent || Character.getType(letter) == Character.COMBINING_SPACING_MARK.toInt() -> out.appendCodePoint(letter)
            Character.isLetterOrDigit(letter) -> {
                if (gap && out.isNotEmpty()) out.append(' ')
                gap = false
                latin = Character.UnicodeScript.of(letter) == Character.UnicodeScript.LATIN
                out.appendCodePoint(letter)
            }
            Character.isWhitespace(letter) -> gap = true
        }
    }
    return Normalizer.normalize(out, Normalizer.Form.NFC)
}

/** One way to write letters and brackets: full-width forms and 「」 become plain ones. */
internal fun unified(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKC)
    .lowercase(Locale.ROOT)
    .replace("&", " and ")
    .replace('ı', 'i')
    .replace(OpenBrackets, "(")
    .replace(CloseBrackets, ")")

private val OpenBrackets = Regex("[\\[【「『〈《〔]")
private val CloseBrackets = Regex("[\\]】」』〉》〕]")
