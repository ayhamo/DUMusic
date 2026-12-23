/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.match


/** Who a listing credits, name by name. */
internal object ArtistCredit {
    // Not the katakana middle dot: it sits inside a name (ジョン・レノン).
    private val SEPARATORS = Regex(
        "[$WS]*(?:[,&/;·|、，×]|${EDGE}and$EDGE|${EDGE}x$EDGE|${EDGE}vs\\.?$EDGE|${EDGE}feat\\.?$EDGE|" +
            "${EDGE}ft\\.?$EDGE|${EDGE}featuring$EDGE|${EDGE}with$EDGE)[$WS]*",
    )

    private const val EXACT = 25
    private const val SHARED = 10

    /** The first credited artist: who a catalogue most likely files the song under. */
    fun primary(artist: String): String {
        val first = TextFold.normalize(artist).split(SEPARATORS).firstOrNull()?.trim().orEmpty()
        return first.takeUnless { it in MatchWords.YOUTUBE_TYPE_LABELS }.orEmpty()
    }

    /** Points for the credits agreeing, 0 when a side has none, null when they name different people. */
    fun score(wanted: String, got: String): Int? {
        val want = names(wanted)
        val have = names(got)
        if (want.isEmpty() || have.isEmpty()) return 0
        if (want.none { w -> have.any { h -> runOf(w, h) || runOf(h, w) } }) return null
        return if (want == have) EXACT else SHARED
    }

    /** Each name as its words, so "Queen" is not found in "Queensrÿche". Single letters go ("A. R. Rahman"). */
    private fun names(value: String): Set<List<String>> =
        TextFold.foldLatin(TextFold.normalize(value))
            .split(SEPARATORS)
            .map { name -> TextFold.words(name).filter { it.length > 1 } }
            .filter { it.isNotEmpty() }
            .toSet()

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
