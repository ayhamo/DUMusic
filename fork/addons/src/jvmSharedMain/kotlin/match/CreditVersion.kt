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
package org.simpmusic.fork.addons.match

/**
 * A bracketed "(<credited artists> Version)" names who sings the release and is not another take
 * (rulebook §7, "Credit versions"). Any other word in it keeps it a version ("Taylor's Version",
 * "… Version Sped Up"). Against a YouTube song, each name must also be one YouTube's side names:
 * "(Baekhyun Version)" is not the song YouTube credits to Suzy.
 */
internal object CreditVersion {
    private val JOINERS = setOf("x", "×", "and", "vs", "the", "with", "feat", "ft", "featuring")

    /**
     * @param named YouTube's title and credit, when [aside] is a row's.
     * @param other the other side's title: an aside both titles carry is agreed on, and stays as it is.
     */
    fun isCredit(aside: String, artist: String, named: String?, other: String?): Boolean {
        if (artist.isBlank()) return false
        val words = folded(aside)
        if (words.size < 2 || words.last() != "version") return false
        if (other != null && normalized(other).windowed(words.size).any { it == words }) return false

        val names = words.dropLast(1)
        val credited = normalized(artist).toSet()
        // A joiner only joins: "(x Version)" credits no one. One that is part of the credit ("The …") may lead.
        fun loose(word: String) = word in JOINERS && word !in credited
        if (loose(names.first()) || loose(names.last())) return false
        if (names.any { it !in credited && it !in JOINERS }) return false
        val people = names.filter { it !in JOINERS }
        if (people.isEmpty() || people.any(MatchWords::takeOrNoise)) return false
        return named == null || normalized(named).toSet().containsAll(people)
    }

    private fun normalized(text: String) = folded(TextFold.normalize(text))

    private fun folded(text: String) = TextFold.words(TextFold.foldLatin(text))
}
