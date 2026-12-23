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
