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
package org.simpmusic.fork.spotifyapp.youtube

import com.maxrave.kotlinytmusicscraper.YouTube
import com.maxrave.kotlinytmusicscraper.models.response.BrowseResponse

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
        check(answer.status == "STATUS_SUCCEEDED") { "not added" }
    }

    override suspend fun remove(playlistId: String, videoId: String, setVideoId: String) =
        succeed(youtube.removeItemYouTubePlaylist(playlistId, videoId, setVideoId))

    private fun succeed(status: Result<Int>) = check(status.getOrThrow() in 200..299) { "refused" }
}
