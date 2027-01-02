/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.match


/** Who a listing credits, name by name. */
internal object ArtistCredit {
    // Not the katakana middle dot: it sits inside a name (ジョン・レノン).
    private val SEPARATORS = Regex(
        "[$WS]*(?:[,&/;·|、，×]|$EDGE(?:and|featuring|with)$EDGE|$EDGE(?:vs|feat|ft)$EDGE\\.?)[$WS]*",
    )

    /** An `x` with a name on either side. The one of "X Ambassadors" or "Lil Nas X" is part of the name. */
    private val X = Regex("(?<=[^$WS])[$WS]+x[$WS]+(?![$WS]*x[$WS])")

    private const val EXACT = 25
    private const val SHARED = 10

    /** The first credited artist: who a catalogue most likely files the song under. */
    fun primary(artist: String): String {
        val first = split(TextFold.normalize(artist)).firstOrNull().orEmpty()
        return first.takeUnless { it in MatchWords.YOUTUBE_TYPE_LABELS }.orEmpty()
    }

    /** Points for the credits agreeing, 0 when a side has none, null when they name different people. */
    fun score(wanted: String, got: String): Int? {
        val want = names(wanted)
        val have = names(got)
        if (want.isEmpty() || have.isEmpty()) return 0
        // Initials ("V", "M/A/R/R/S") are written in too many ways to refuse a row by: "V (BTS)", "MARRS".
        if (want.none { isIn(it, have) }) return if (isInitials(wanted) || isInitials(got)) 0 else null
        return if (want == have) EXACT else SHARED
    }

    private fun split(normalized: String) = normalized.split(SEPARATORS).flatMap { it.trim().split(X) }.map { it.trim() }

    /**
     * Each name as its words, so "Queen" is not found in "Queensrÿche". Single letters go ("A. R. Rahman"), unless
     * they are all there is ("V", "R.E.M.").
     */
    fun names(value: String): Set<List<String>> =
        split(TextFold.foldLatin(TextFold.normalize(value)))
            .map { name ->
                val words = TextFold.words(name)
                words.filter { it.length > 1 }.ifEmpty { listOf(words.joinToString("")) }
            }
            .filter { it != listOf("") }
            .toSet()

    /** Whether every name of the credit is nothing but one-letter words. */
    private fun isInitials(value: String): Boolean {
        val all = split(TextFold.foldLatin(TextFold.normalize(value))).map(TextFold::words).filter { it.isNotEmpty() }
        return all.isNotEmpty() && all.all { name -> name.all { it.length <= 1 } }
    }

    /** Whether [names] has [name], be it longer or shorter there. */
    fun isIn(name: List<String>, names: Set<List<String>>) = names.any { runOf(it, name) || runOf(name, it) }

    private fun runOf(outer: List<String>, inner: List<String>) =
        inner.size <= outer.size && outer.windowed(inner.size).any { it == inner }

    /** Whether [text] is nothing but words of [artist]: the "Artist - Title" upload shape. */
    fun isName(text: String, artist: String): Boolean {
        if (artist.isBlank()) return false
        val words = TextFold.words(text)
        val credited = TextFold.words(TextFold.normalize(artist)).toSet()
        return words.isNotEmpty() && words.all { it in credited }
    }
}
