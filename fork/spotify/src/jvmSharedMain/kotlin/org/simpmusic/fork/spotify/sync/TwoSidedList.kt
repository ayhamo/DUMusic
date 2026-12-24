/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.sync

import org.simpmusic.fork.spotify.developer.DeveloperApi
import org.simpmusic.fork.spotify.model.Listing
import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.model.YouTubeSong

/** A list that exists on both services: liked songs, or a pair of playlists. */
internal interface TwoSidedList {
    /** For [SyncStore]. */
    val id: String

    /** The services list liked songs newest first; they are added oldest first to end up in the same order. */
    val newestFirst: Boolean

    /** Adding a song that is there already makes a second one of it. A like stays one like. */
    val canRepeat: Boolean

    /** Null when the list doesn't exist. */
    suspend fun onSpotify(): Listing<SpotifySong>?

    suspend fun onYouTube(): Listing<YouTubeSong>?

    /** [goOn] is called before each change sent, and throws when no more may be made. */
    suspend fun add(side: Side, ids: List<String>, goOn: suspend () -> Unit)

    suspend fun remove(side: Side, ids: List<String>, goOn: suspend () -> Unit)
}

internal class LikedSongs(private val spotify: DeveloperApi, private val youtube: YouTubeAccount) : TwoSidedList {
    override val id = SyncStore.LIKED_SONGS
    override val newestFirst = true
    override val canRepeat = false

    override suspend fun onSpotify() = spotify.likedSongs()

    override suspend fun onYouTube() = youtube.likedSongs()

    override suspend fun add(side: Side, ids: List<String>, goOn: suspend () -> Unit) =
        if (side == Side.Spotify) spotify.like(ids) else youtube.like(ids, goOn)

    override suspend fun remove(side: Side, ids: List<String>, goOn: suspend () -> Unit) =
        if (side == Side.Spotify) spotify.unlike(ids) else youtube.unlike(ids, goOn)
}

internal class PairedPlaylists(
    override val id: String,
    private val spotifyId: String,
    private val youtubeId: String,
    /** The side made in this run. It is empty, whatever the service lists yet. */
    private val justMade: Side?,
    private val spotify: DeveloperApi,
    private val youtube: YouTubeAccount,
) : TwoSidedList {
    override val newestFirst = false
    override val canRepeat = true

    override suspend fun onSpotify() = if (justMade == Side.Spotify) Empty else spotify.playlistSongs(spotifyId)

    override suspend fun onYouTube() = if (justMade == Side.YouTube) Empty else youtube.playlistSongs(youtubeId)

    override suspend fun add(side: Side, ids: List<String>, goOn: suspend () -> Unit) =
        if (side == Side.Spotify) spotify.addToPlaylist(spotifyId, ids) else youtube.addToPlaylist(youtubeId, ids, goOn)

    override suspend fun remove(side: Side, ids: List<String>, goOn: suspend () -> Unit) =
        if (side == Side.Spotify) spotify.removeFromPlaylist(spotifyId, ids) else youtube.removeFromPlaylist(youtubeId, ids, goOn)

    private companion object {
        val Empty = Listing<Nothing>(emptyList(), complete = true)
    }
}
