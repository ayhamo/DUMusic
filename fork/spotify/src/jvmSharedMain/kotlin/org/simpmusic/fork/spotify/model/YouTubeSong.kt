/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
