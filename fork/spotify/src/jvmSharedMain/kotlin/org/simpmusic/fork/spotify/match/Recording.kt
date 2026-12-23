/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.match

import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.model.YouTubeSong

/** A song on either service, as much of it as matching looks at. */
internal class Recording(
    val id: String,
    val title: String,
    val artists: List<String>,
    /** 0 when unknown. */
    val durationMs: Long = 0,
    /** It was once heard for this long, so it can't be shorter. */
    val atLeastMs: Long = 0,
    val explicit: Boolean = false,
    val isVideo: Boolean = false,
)

internal fun SpotifySong.recording() = Recording(uri, title, artists, durationMs, explicit = explicit)

internal fun YouTubeSong.recording() =
    Recording(videoId, title, artists.map { it.name }, durationMs, explicit = explicit, isVideo = isVideo)
