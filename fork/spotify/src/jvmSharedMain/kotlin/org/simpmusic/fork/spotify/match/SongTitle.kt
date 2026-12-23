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

/** A song title taken apart: the name itself, and what its brackets and its " - …" ending say about the recording. */
internal class SongTitle(title: String) {
    private val text = unified(title).replace(Guests, "")
    private val notes: List<String> =
        Brackets.findAll(text).map { plainText(it.value) }.toList() + Ending.findAll(text.replace(Brackets, "")).map { plainText(it.value) }

    /** "Song (feat. X) - Remastered 2011" is "song". */
    val name: String = plainText(text.replace(Brackets, "").replace(Ending, "")).ifEmpty { plainText(title) }

    /** What makes it another recording: live, remix, sped up… Only read from [notes], so "Live Forever" isn't live. */
    val versions: Set<String> = Versions.filterValues { it.foundInNotes() }.keys

    val isRemaster: Boolean = Remaster.foundInNotes()

    /** The year of the remaster: 2009's and 2015's "Hey Jude" are different masters. */
    val remasterYear: String? = if (isRemaster) notes.firstNotNullOfOrNull { Year.find(it)?.value } else null

    /** Bracketed words that say something this list doesn't know, so they may name another song. */
    val otherNotes: Set<String> = notes.filterNot { it.startsWith("from ") }
        .flatMap { it.split(' ') }
        .filterTo(HashSet()) { word -> word.isNotEmpty() && word !in PlainNotes && !word.all(Char::isDigit) }

    /** Which part it is: "(Part 1)" and "(Part 2)" are two songs. Years say something about the release instead. */
    val numbers: Set<String> = notes.filterNot { it.startsWith("from ") }
        .flatMap { it.split(' ') }
        .filterTo(HashSet()) { word -> word in RomanNumbers || (word.isNotEmpty() && word.all(Char::isDigit) && !Year.matches(word)) }

    private fun List<String>.foundInNotes() = any { phrase -> notes.any { " $phrase " in " $it " } }

    companion object {
        /** A result that is one of these when the wanted song isn't is a copy by someone else. */
        val KnockOffs = setOf("karaoke", "cover", "instrumental", "sped up", "slowed", "tribute", "8d")

        private val Guests = Regex("\\s*\\((?:feat|ft|featuring|with)\\b\\.?[^)]*\\)")
        private val Brackets = Regex("\\s*\\([^)]*\\)")
        private val Ending = Regex("\\s+[-–—]\\s+.*$")
        private val Year = Regex("\\b(?:19|20)\\d\\d\\b")
        private val RomanNumbers = setOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x")
        private val Remaster = listOf("remaster", "remastered", "remasterizado", "remasterise")

        // "mix" alone is missing on purpose: an "Original Mix" is the song itself.
        private val Versions = mapOf(
            "live" to listOf("live", "en vivo", "ao vivo", "en directo", "concert"),
            "acoustic" to listOf("acoustic", "acustico", "acoustique", "stripped"),
            "demo" to listOf("demo"),
            "remix" to listOf("remix", "rmx", "vip mix", "rework", "flip"),
            "edit" to listOf("edit"),
            "extended" to listOf("extended", "club mix"),
            "instrumental" to listOf("instrumental"),
            "unplugged" to listOf("unplugged"),
            "acapella" to listOf("acapella", "a cappella"),
            "orchestral" to listOf("orchestral", "symphonic"),
            "rerecorded" to listOf("taylors version", "rerecorded", "re recorded"),
            "sped up" to listOf("sped up", "speed up", "nightcore"),
            "slowed" to listOf("slowed", "reverb"),
            "karaoke" to listOf("karaoke", "made famous"),
            "cover" to listOf("cover"),
            "tribute" to listOf("tribute"),
            "8d" to listOf("8d"),
        )

        private val PlainNotes: Set<String> = (Versions.values.flatten() + Remaster).flatMap { it.split(' ') }.toSet() + setOf(
            "version", "edition", "original", "album", "single", "explicit", "clean", "mono", "stereo", "deluxe", "bonus",
            "track", "radio", "mix", "official", "oficial", "officiel", "hd", "hq", "audio", "video", "music", "lyric", "lyrics", "visualizer", "the", "from", "vault", "at", "in",
        )
    }
}
