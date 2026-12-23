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
