/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.match

import org.simpmusic.fork.addons.Song
import org.simpmusic.fork.addons.protocol.SearchRow

/** The addon matcher for other catalogues: which of some search results is the same recording as a song. */
object SameSong {
    class Row(val id: String, val title: String, val artist: String, val album: String?, val durationSec: Double?, val explicit: Boolean?)

    /** The surest of [rows], or null when none is [song]. */
    fun of(song: Song, rows: List<Row>): Row? {
        val searched = rows.map { SearchRow(id = it.id, title = it.title, artist = it.artist, album = it.album, durationSec = it.durationSec, explicit = it.explicit) }
        val best = TrackMatcher.ranked(searched, ChannelName.tidy(song)).firstOrNull() ?: return null
        return rows.first { it.id == best.id }
    }
}
