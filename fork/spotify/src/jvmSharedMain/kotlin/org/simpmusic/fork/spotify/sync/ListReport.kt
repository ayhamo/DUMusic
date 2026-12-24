/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
    /** Names those removals, for [TwoWaySync.run]: the user's word is only about the ones shown. */
    val held: Set<String> = emptySet(),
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
