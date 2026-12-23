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

/** What one run did to one list. */
data class ListReport(
    val list: String,
    /** The list's name; null for liked songs. */
    val name: String? = null,
    val addedToSpotify: Int = 0,
    val addedToYouTube: Int = 0,
    val removedFromSpotify: Int = 0,
    val removedFromYouTube: Int = 0,
    /** Removals waiting for the user's word, because there are suspiciously many. */
    val heldRemovals: Int = 0,
    /** On Spotify only, without a sure match on YouTube Music yet. */
    val notOnYouTube: Int = 0,
    val notOnSpotify: Int = 0,
    /** Songs are left to look up or add, so another run soon is worth it. */
    val unfinished: Boolean = false,
    val untouched: Untouched? = null,
)

/** Why a list was left as it is. */
enum class Untouched {
    /** A service didn't show the whole list. */
    PartialListing,

    /** A service shows an empty list where there were songs. */
    SuspiciouslyEmpty,

    /** The playlist was deleted on one side. The other one stays. */
    DeletedByUser,

    /** Spotify or YouTube Music refused or failed for this list. */
    Failed,
}

/** What turning a list's sync on would do, as far as known without searching. */
data class SyncPreview(val onBoth: Int, val onlySpotify: Int, val onlyYouTube: Int)
