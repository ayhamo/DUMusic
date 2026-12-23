/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
