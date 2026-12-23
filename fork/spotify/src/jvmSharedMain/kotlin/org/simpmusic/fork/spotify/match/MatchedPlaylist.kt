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

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.web.SpotifyLibrary

/** A row of an opened Spotify playlist. [match] is null for a song without an artist, which can't be looked up. */
data class MatchedSong(val song: SpotifySong, val match: SongMatch?)

/** Opens Spotify playlists, Liked Songs and mixes as lists the app can play. */
class MatchedPlaylist(private val library: SpotifyLibrary, private val matcher: SongMatcher) {
    /** First the rows as their pages arrive, with the matches already known; then again every few matches found. */
    fun open(playlistId: String): Flow<List<MatchedSong>> = flow {
        val songs = ArrayList<SpotifySong>()
        val matches = HashMap<String, SongMatch>()
        fun rows() = songs.map { MatchedSong(it, matches[SongKey.of(it)]) }

        library.songs(playlistId).collect { page ->
            songs += page
            matcher.remember(page)
            matches += matcher.get(page.map(SongKey::of))
            emit(rows())
        }
        var unseen = 0
        matcher.findDue(songs.map(SongKey::of), limit = Int.MAX_VALUE) { found ->
            matches[found.key] = found
            if (++unseen >= SHOW_EVERY) {
                unseen = 0
                emit(rows())
            }
        }
        if (unseen > 0) emit(rows())
    }

    private companion object {
        const val SHOW_EVERY = 5
    }
}
