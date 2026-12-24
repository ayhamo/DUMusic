/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.lists

import com.maxrave.domain.data.model.browse.album.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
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

    override fun open(id: String): Flow<List<SpotifyRow>> = opened.open(id).map { it.map(::row) }.catch { throw trouble(it) }.flowOn(Dispatchers.Default)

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
