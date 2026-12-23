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

import kotlinx.serialization.Serializable

/** A YouTube Music song with what a queue, a playlist and SimpMusic's statistics need to know of it. */
@Serializable
data class YouTubeSong(
    val videoId: String,
    val title: String,
    val artists: List<YouTubeArtist>,
    val durationMs: Long = 0,
    val albumId: String? = null,
    val album: String? = null,
    val imageUrl: String? = null,
    val explicit: Boolean = false,
    /** A music video and not the song itself. */
    val isVideo: Boolean = false,
)

@Serializable
data class YouTubeArtist(val name: String, val channelId: String? = null)
