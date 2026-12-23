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

import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.model.YouTubeSong

/**
 * One text per song: its name, main artist and version. The same song from a playlist, Liked Songs and the history gets
 * the same key and is looked up once; its live version gets another, and so does "(Part 2)".
 */
object SongKey {
    fun of(title: String, artist: String): String {
        val parts = SongTitle(title)
        val notes = (parts.otherNotes + parts.numbers).map { if (it == "pt") "part" else it }.toSortedSet()
        return (listOf(parts.name, ArtistNames.plain(ArtistNames.main(artist)), parts.versions.sorted().joinToString("+")) +
            listOfNotNull(notes.joinToString("+").ifEmpty { null })).joinToString("|")
    }

    /** The key without what other brackets say. All keys were like this at first, and saved ones may still be. */
    internal fun withoutNotes(key: String): String = key.split('|').take(3).joinToString("|")

    fun of(song: SpotifySong): String = of(song.title, song.artists.firstOrNull().orEmpty())

    fun of(song: YouTubeSong): String = of(song.title, song.artists.firstOrNull()?.name.orEmpty())

    /** The name alone: the two kinds of history download may credit a different artist for one play. */
    fun name(title: String): String = SongTitle(title).name
}
