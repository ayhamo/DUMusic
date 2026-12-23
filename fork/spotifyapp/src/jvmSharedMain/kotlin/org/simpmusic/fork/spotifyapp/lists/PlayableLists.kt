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
package org.simpmusic.fork.spotifyapp.lists

import com.maxrave.domain.data.model.browse.album.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.simpmusic.fork.spotify.match.Certainty
import org.simpmusic.fork.spotify.match.MatchedPlaylist
import org.simpmusic.fork.spotify.match.MatchedSong
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.match.YouTubeSearch
import org.simpmusic.fork.spotify.model.SpotifyPlaylist
import org.simpmusic.fork.spotify.model.YouTubeSong
import org.simpmusic.fork.spotify.web.MadeForYou
import org.simpmusic.fork.spotify.web.SpotifyLibrary
import org.simpmusic.fork.spotifyapp.Found
import org.simpmusic.fork.spotifyapp.SpotifyListInfo
import org.simpmusic.fork.spotifyapp.SpotifyLists
import org.simpmusic.fork.spotifyapp.SpotifyRow
import org.simpmusic.fork.spotifyapp.youtube.toTrack
import org.simpmusic.fork.spotifyapp.youtube.toYouTubeSong

class PlayableLists(
    private val library: SpotifyLibrary,
    private val madeForYou: MadeForYou,
    private val matcher: SongMatcher,
    private val youtube: YouTubeSearch,
    /** Keeps the choice and moves what depends on it. */
    private val choose: suspend (key: String, song: YouTubeSong?) -> Unit,
) : SpotifyLists {
    private val opened = MatchedPlaylist(library, matcher)

    override suspend fun playlists() = orTrouble { library.playlists().map(::info) }

    override suspend fun mixes() = orTrouble { madeForYou.mixes().map(::info) }

    override fun open(id: String): Flow<List<SpotifyRow>> = opened.open(id).map { it.map(::row) }.catch { throw trouble(it) }

    override suspend fun suggestions(key: String): List<Track> {
        val match = matcher.get(listOf(key))[key] ?: return emptyList()
        return (listOfNotNull(match.song) + match.candidates).distinctBy { it.videoId }.map { it.toTrack() }
    }

    override suspend fun search(query: String) = orTrouble { youtube.songs(query).map { it.toTrack() } }

    override suspend fun correct(key: String, track: Track?) = choose(key, track?.toYouTubeSong())

    private fun info(list: SpotifyPlaylist) = SpotifyListInfo(list.id, list.name, list.ownerName, list.imageUrl, list.isLikedSongs)

    private fun row(it: MatchedSong) = SpotifyRow(
        title = it.song.title,
        artists = it.song.artists.joinToString(", "),
        imageUrl = it.song.imageUrl,
        found = when (it.match?.certainty) {
            Certainty.Sure -> Found.Sure
            Certainty.Unsure -> Found.Guess
            Certainty.Pending -> Found.Looking
            Certainty.None, null -> Found.Missing
        },
        track = it.match?.song?.toTrack(),
        key = it.match?.key,
    )
}
