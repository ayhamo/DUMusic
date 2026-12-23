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
