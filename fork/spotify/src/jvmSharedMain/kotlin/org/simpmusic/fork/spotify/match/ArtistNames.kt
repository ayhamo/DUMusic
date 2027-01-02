/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.match

/** Artist names as they are compared. "The Beatles" and "Beatles" are one, and so are "Artist" and "Artist - Topic". */
internal object ArtistNames {
    private val Guest = Regex("\\s+(?:feat\\.?|ft\\.?|featuring)\\s+|\\s*;\\s*", RegexOption.IGNORE_CASE)
    private val Separator = Regex("\\s*(?:,\\s*(?:&|and\\s)|,|&|•|\\s+x\\s+|\\s+and\\s+)\\s*", RegexOption.IGNORE_CASE)

    fun plain(name: String): String = plainText(name.removeSuffix(" - Topic")).removePrefix("the ").replace(" ", "")

    /** The main artist of a credit. "&" and commas stay: Earth, Wind & Fire is one name. */
    fun main(credit: String): String =
        credit.removeSuffix(" - Topic").split(Guest).firstOrNull { it.isNotBlank() }?.trim() ?: credit.trim()

    /** The names in "X & Y", one by one. */
    fun each(credit: String): Set<String> = credit.split(Guest).flatMap { it.split(Separator) }.map(::plain).filterTo(HashSet()) { it.isNotEmpty() }

    /** Every name a list of credits may mean: each credit whole, and its parts. */
    fun all(credits: List<String>): Set<String> = credits
        .flatMap { credit -> listOf(credit) + credit.split(Guest).flatMap { listOf(it) + it.split(Separator) } }
        .map(::plain)
        .filterTo(HashSet()) { it.isNotEmpty() }
}
