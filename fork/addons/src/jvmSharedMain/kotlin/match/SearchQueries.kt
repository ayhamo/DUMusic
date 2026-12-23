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

import org.simpmusic.fork.addons.Song

/** What to ask an addon's search for a song, best first (rulebook §3). */
internal object SearchQueries {
    private const val LATIN = "abcdefghijklmnopqrstuvwxyz0123456789 "

    /**
     * The title with the first artist, then the title alone (some catalogues credit the composer or
     * the film), then a kana title's other spelling.
     */
    fun of(song: Song): List<String> {
        val title = TitleParser.searchable(song.title, song.artist)
        if (title.isBlank()) return emptyList()
        val artist = ArtistCredit.primary(song.artist)
        val romaji = Romaji.of(title).trim().takeIf { it.isNotBlank() && it != title && it.all { c -> c in LATIN } }
        val otherScript = romaji ?: TitleParser.scriptMates(song.title).firstOrNull { it.isNotBlank() && it != title }
        return listOfNotNull("$title $artist".takeIf { artist.isNotBlank() }, title, otherScript).distinct()
    }
}
