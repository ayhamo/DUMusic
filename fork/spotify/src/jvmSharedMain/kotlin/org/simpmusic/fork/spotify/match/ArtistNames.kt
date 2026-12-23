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
package org.simpmusic.fork.spotify.match

/** Artist names as they are compared. "The Beatles" and "Beatles" are one, and so are "Artist" and "Artist - Topic". */
internal object ArtistNames {
    private val Guest = Regex("\\s+(?:feat\\.?|ft\\.?|featuring)\\s+|\\s*;\\s*", RegexOption.IGNORE_CASE)
    private val Separator = Regex("\\s*(?:,|&|•|\\s+x\\s+|\\s+and\\s+)\\s*", RegexOption.IGNORE_CASE)

    fun plain(name: String): String = plainText(name.removeSuffix(" - Topic")).removePrefix("the ").replace(" ", "")

    /** The main artist of a credit. "&" and commas stay: Earth, Wind & Fire is one name. */
    fun main(credit: String): String =
        credit.removeSuffix(" - Topic").split(Guest).firstOrNull { it.isNotBlank() }?.trim() ?: credit.trim()

    /** Every name a list of credits may mean: each credit whole, and its parts. */
    fun all(credits: List<String>): Set<String> = credits
        .flatMap { credit -> listOf(credit) + credit.split(Guest).flatMap { listOf(it) + it.split(Separator) } }
        .map(::plain)
        .filterTo(HashSet()) { it.isNotEmpty() }
}
