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

import kotlinx.serialization.Serializable
import org.simpmusic.fork.spotify.model.YouTubeSong

/** What is known about finding one Spotify song on YouTube Music. One database row, or one JSON value. */
@Serializable
data class SongMatch(
    /** From [SongKey]. */
    val key: String,
    val title: String,
    val artists: List<String>,
    val album: String? = null,
    val durationMs: Long = 0,
    val atLeastMs: Long = 0,
    val isrc: String? = null,
    val explicit: Boolean = false,
    val certainty: Certainty = Certainty.Pending,
    /** The match when sure, the best guess when unsure. */
    val song: YouTubeSong? = null,
    /** Up to three results to choose from. */
    val candidates: List<YouTubeSong> = emptyList(),
    /** Set by the user, so no search changes it. */
    val chosenByUser: Boolean = false,
    val lookedUpAtMs: Long = 0,
)

/** Not [SongMatch.key] when an earlier version saved it, which may have given two songs one key. */
internal fun SongMatch.keyToday(): String = SongKey.of(title, artists.firstOrNull().orEmpty())

/** Where matches are kept. A database table with [SongMatch.key] as its key fits. */
interface MatchStore {
    suspend fun get(keys: Collection<String>): List<SongMatch>

    /** Adds or replaces, all of them or none. */
    suspend fun put(matches: List<SongMatch>)

    /** For the screen where the user checks matches. */
    suspend fun withCertainty(certainty: Certainty): List<SongMatch>
}

/** YouTube Music's song search. Throws when it couldn't be asked. */
fun interface YouTubeSearch {
    suspend fun songs(query: String): List<YouTubeSong>
}
