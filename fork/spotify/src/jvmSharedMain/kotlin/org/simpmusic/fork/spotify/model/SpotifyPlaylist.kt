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
package org.simpmusic.fork.spotify.model

data class SpotifyPlaylist(
    val id: String,
    val name: String,
    val ownerId: String? = null,
    val ownerName: String? = null,
    val imageUrl: String? = null,
    val collaborative: Boolean = false,
) {
    val isLikedSongs: Boolean get() = id == LIKED_SONGS

    companion object {
        /** Liked Songs isn't a playlist to Spotify; the app shows it as one under this id. */
        const val LIKED_SONGS = "liked"
    }
}
