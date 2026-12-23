/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.model

import kotlinx.serialization.Serializable

@Serializable
data class SpotifySong(
    /** `spotify:track:…` */
    val uri: String,
    val title: String,
    /** In Spotify's order, the main one first. */
    val artists: List<String>,
    val album: String? = null,
    val durationMs: Long = 0,
    val isrc: String? = null,
    val explicit: Boolean = false,
    val imageUrl: String? = null,
    /** When it was liked or put in the playlist, 0 when Spotify didn't say. */
    val addedAtMs: Long = 0,
)
