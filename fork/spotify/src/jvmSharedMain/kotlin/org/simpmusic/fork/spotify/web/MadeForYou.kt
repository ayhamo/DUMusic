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
package org.simpmusic.fork.spotify.web

import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotify.http.obj
import org.simpmusic.fork.spotify.http.objects
import org.simpmusic.fork.spotify.http.text
import org.simpmusic.fork.spotify.model.SpotifyPlaylist

/**
 * Discover Weekly, Release Radar, the Daily Mixes and what else Spotify makes for the user.
 *
 * Two sources: Spotify's "Made For You" shelf, and the mixes the user saved to the library. The shelf answered
 * "too many requests" in every test, so expect mostly the saved ones.
 */
class MadeForYou(private val player: WebPlayer, private val library: SpotifyLibrary) {
    /** Fails only when neither source could be read. */
    suspend fun mixes(): List<SpotifyPlaylist> {
        val shelf = attempt { shelf() }
        val saved = attempt { library.playlists().filter { it.ownerName.equals("Spotify", ignoreCase = true) } }
        if (shelf.isFailure) saved.exceptionOrNull()?.let { throw it }
        return (shelf.getOrDefault(emptyList()) + saved.getOrDefault(emptyList())).distinctBy { it.id }
    }

    private suspend fun shelf(): List<SpotifyPlaylist> =
        player.api("/browse/categories/$MADE_FOR_YOU/playlists?limit=50").obj("playlists")?.objects("items").orEmpty()
            .mapNotNull { playlist ->
                SpotifyPlaylist(
                    id = playlist.text("id") ?: return@mapNotNull null,
                    name = playlist.text("name") ?: return@mapNotNull null,
                    ownerId = playlist.obj("owner")?.text("id"),
                    ownerName = playlist.obj("owner")?.text("display_name"),
                    imageUrl = playlist.objects("images").firstOrNull()?.text("url"),
                )
            }

    private suspend fun <T> attempt(read: suspend () -> T): Result<T> = try {
        Result.success(read())
    } catch (e: SpotifyException) {
        Result.failure(e)
    }

    private companion object {
        const val MADE_FOR_YOU = "0JQ5DAt0tbjZptfcdMSKl3"
    }
}
