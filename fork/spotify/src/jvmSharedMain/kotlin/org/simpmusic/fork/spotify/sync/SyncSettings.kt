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
package org.simpmusic.fork.spotify.sync

import kotlinx.serialization.Serializable

/** What the user chose, and how the last run went. Everything is off at first. */
@Serializable
data class SyncSettings(
    val likes: Boolean = false,
    val playlists: PlaylistChoice = PlaylistChoice(),
    /** Also take a song away on one side when the user took it away on the other. Off: the sync only ever adds. */
    val carryRemovals: Boolean = false,
    /** The two accounts the memory belongs to. */
    val spotifyUser: String? = null,
    val youtubeChannel: String? = null,
    val lastRunMs: Long = 0,
    val failures: Int = 0,
    /** Nothing runs before this. */
    val pausedUntilMs: Long = 0,
) {
    val isOn: Boolean get() = likes || playlists.any
}

@Serializable
data class PlaylistChoice(
    /** Every playlist the user owns, on both services. */
    val all: Boolean = false,
    val spotifyIds: Set<String> = emptySet(),
    val youtubeIds: Set<String> = emptySet(),
) {
    val any: Boolean get() = all || spotifyIds.isNotEmpty() || youtubeIds.isNotEmpty()
}
