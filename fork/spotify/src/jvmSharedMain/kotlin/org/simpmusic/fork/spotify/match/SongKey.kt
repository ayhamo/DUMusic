/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
