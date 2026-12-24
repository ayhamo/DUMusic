/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.youtube

import com.maxrave.kotlinytmusicscraper.YouTube
import com.maxrave.kotlinytmusicscraper.models.response.BrowseResponse
import org.simpmusic.fork.spotify.sync.SongRefused

/** What the sync asks of YouTube Music, one request each. Every function throws when it fails. */
interface YouTubeCalls {
    suspend fun page(browseId: String): BrowseResponse

    suspend fun nextPage(token: String): BrowseResponse

    suspend fun like(videoId: String)

    suspend fun unlike(videoId: String)

    /** A private, empty playlist; returns its id. */
    suspend fun create(name: String): String

    suspend fun rename(playlistId: String, name: String)

    suspend fun add(playlistId: String, videoId: String)

    suspend fun remove(playlistId: String, videoId: String, setVideoId: String)
}

class SignedInYouTube(private val youtube: YouTube) : YouTubeCalls {
    override suspend fun page(browseId: String) = youtube.customQuery(browseId, params = "wAEB").getOrThrow()

    override suspend fun nextPage(token: String) = youtube.customQuery(browseId = null, continuation = token).getOrThrow()

    override suspend fun like(videoId: String) = succeed(youtube.addToLiked(videoId))

    override suspend fun unlike(videoId: String) = succeed(youtube.removeFromLiked(videoId))

    override suspend fun create(name: String) = youtube.createPlaylist(name, null).getOrThrow().playlistId.removePrefix("VL")

    override suspend fun rename(playlistId: String, name: String) = succeed(youtube.editPlaylist(playlistId, name))

    override suspend fun add(playlistId: String, videoId: String) {
        val answer = youtube.addPlaylistItem(playlistId, videoId).getOrThrow()
        if (answer.status != "STATUS_SUCCEEDED") throw SongRefused()
    }

    override suspend fun remove(playlistId: String, videoId: String, setVideoId: String) =
        succeed(youtube.removeItemYouTubePlaylist(playlistId, videoId, setVideoId))

    private fun succeed(status: Result<Int>) = check(status.getOrThrow() in 200..299) { "refused" }
}
