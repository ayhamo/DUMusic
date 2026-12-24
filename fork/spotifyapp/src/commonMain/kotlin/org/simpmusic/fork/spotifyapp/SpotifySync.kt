/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** Two-way sync of likes and playlists, through a developer app the user makes at Spotify. Needs Premium. Off at first. */
interface SpotifySync {
    val state: StateFlow<SyncState>

    /** What the user enters in Spotify's dashboard, exactly. */
    val redirectAddress: String

    fun isClientId(text: String): Boolean

    /** Reads the state again. */
    suspend fun refresh()

    /** Waits for the user to agree on Spotify's page, which [openBrowser] opens. [page] is what the browser shows afterwards. */
    fun connect(clientId: String, page: String, openBrowser: (String) -> Unit)

    fun stopConnecting()

    /** Also turns the sync off. */
    fun disconnect()

    /** The playlists the user can choose from. */
    suspend fun playlists(): PlaylistsToSync

    /** What a sync with [choice] would do. Changes nothing. */
    suspend fun preview(choice: SyncChoice): SyncForecast

    /** Saves [choice] and starts a sync. Refused, with false, unless this very choice was the last one previewed. */
    suspend fun turnOn(choice: SyncChoice): Boolean

    fun turnOff()

    fun syncNow()

    /** The user agrees to the many removals a sync held back, as [list] showed them, and to no others. */
    fun allowRemovals(list: ListOutcome)

    /** Forgets what was synced, for other accounts. No song or playlist is touched. */
    fun startOver()
}

data class SyncState(
    /** The name of the Spotify account; null while not connected. */
    val account: String? = null,
    /** Spotify ended the connection; connecting again helps. */
    val connectionEnded: Boolean = false,
    val connecting: Boolean = false,
    val connectTrouble: ConnectTrouble? = null,
    val choice: SyncChoice = SyncChoice(),
    val running: Boolean = false,
    val report: SyncReport? = null,
) {
    enum class ConnectTrouble { Refused, PortTaken, Failed }
}

data class SyncChoice(
    val likes: Boolean = false,
    /** Every playlist the user owns on either side, also later ones. */
    val allPlaylists: Boolean = false,
    val spotifyIds: Set<String> = emptySet(),
    val youtubeIds: Set<String> = emptySet(),
    /** Also carry removals over. Off: the sync only adds. */
    val removals: Boolean = false,
) {
    val any: Boolean get() = likes || allPlaylists || spotifyIds.isNotEmpty() || youtubeIds.isNotEmpty()
}

data class NamedPlaylist(
    val id: String,
    val name: String,
    /** False for one that somebody else shares with the user. "All playlists" leaves it out. */
    val own: Boolean = true,
)

data class PlaylistsToSync(val onSpotify: List<NamedPlaylist>, val onYouTube: List<NamedPlaylist>)

data class SyncForecast(
    /** Null when liked songs aren't chosen. */
    val likes: Likes? = null,
    /** Names of playlists both sides have, which will be brought together. */
    val joined: List<String> = emptyList(),
    /** Names of playlists that will be made. */
    val newOnYouTube: List<String> = emptyList(),
    val newOnSpotify: List<String> = emptyList(),
) {
    sealed interface Likes {
        data class Count(val onBoth: Int, val onlySpotify: Int, val onlyYouTube: Int) : Likes

        /** One of the lists can't be read whole, so it won't be synced. */
        data object Unreadable : Likes
    }
}

/** What the last sync did. */
@Serializable
data class SyncReport(
    val atMs: Long,
    val lists: List<ListOutcome> = emptyList(),
    val problem: Problem? = null,
    /** With [Problem.Paused]: until when. */
    val pausedUntilMs: Long = 0,
) {
    enum class Problem { NotConnected, NotSignedInToYouTube, OtherSpotifyAccount, OtherYouTubeAccount, Paused, Failed }
}

@Serializable
data class ListOutcome(
    val id: String,
    /** Null for liked songs, and when it is about all playlists. */
    val name: String? = null,
    val isLikes: Boolean = false,
    val addedToSpotify: Int = 0,
    val addedToYouTube: Int = 0,
    val removedFromSpotify: Int = 0,
    val removedFromYouTube: Int = 0,
    val heldRemovals: Int = 0,
    /** Which ones, as the sync names them. */
    val held: Set<String> = emptySet(),
    val notOnYouTube: Int = 0,
    val notOnSpotify: Int = 0,
    val unfinished: Boolean = false,
    val untouched: Reason? = null,
) {
    enum class Reason { PartialListing, SuspiciouslyEmpty, DeletedByUser, Failed }
}
