/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

/** What is left of ㅎ, ㄶ and ㅀ, by the number of the final consonant. */
private val WITHOUT_HIEUT = mapOf(27 to "", 6 to "n", 15 to "l")

/** ㄱ, ㄷ and ㅈ take the ㅎ in; before ㅅ and a vowel it is silent. By the number of the first consonant. */
private val AFTER_HIEUT = mapOf(0 to "k", 3 to "t", 12 to "ch", 9 to "s", 11 to "")

/**
 * How a syllable's final ㅎ and the first consonant of the next one are written: 좋다 is "jota", 좋아 "joa" and 좋습니다
 * "joseumnida". Null when [final] has no ㅎ, or before another consonant. The rule is Prism's (GPL-3.0).
 */
internal fun finalHieut(
    final: Int,
    nextInitial: Int,
): Pair<String, String>? {
    val left = WITHOUT_HIEUT[final] ?: return null
    return AFTER_HIEUT[nextInitial]?.let { left to it }
}
