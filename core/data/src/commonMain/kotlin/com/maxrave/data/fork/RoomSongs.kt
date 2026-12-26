/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.listentogether.ListenTogetherRoom
import com.maxrave.domain.data.model.listentogether.RoomTrack
import com.maxrave.domain.data.model.searchResult.songs.Album
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import com.maxrave.domain.data.player.PlayerConstants
import com.maxrave.domain.mediaservice.player.MediaPlayerInterface

/** The room's songs as a player queue: the current one leads, the others follow, none twice. */
internal fun ListenTogetherRoom.songs(): List<RoomTrack> =
    (listOfNotNull(currentTrack) + queue)
        .filter { it.id.isNotBlank() }
        .distinctBy { it.id }

/** Whether the player is on the first of [songs] with exactly these in its queue, so nothing needs loading. */
internal fun MediaPlayerInterface.holds(songs: List<RoomTrack>): Boolean =
    songs.isNotEmpty() &&
        currentMediaItem?.mediaId == songs.first().id &&
        playbackState != PlayerConstants.STATE_IDLE && // also what a failed song leaves
        getCurrentMediaTimeLine().map { it.mediaId }.toSet() == songs.map { it.id }.toSet()

/** For the queue screen; the room knows no more about a song than this. */
internal fun RoomTrack.toTrack(): Track =
    Track(
        album = album.ifBlank { null }?.let { Album(id = "", name = it) },
        artists = artist.ifBlank { null }?.let { listOf(Artist(id = null, name = it)) },
        duration = null,
        durationSeconds = (durationMs / 1000).toInt().takeIf { it > 0 },
        isAvailable = true,
        isExplicit = false,
        likeStatus = null,
        thumbnails = thumbnail.ifBlank { null }?.let { listOf(Thumbnail(height = 544, url = it, width = 544)) },
        title = title,
        videoId = id,
        videoType = null,
        category = null,
        feedbackTokens = null,
        resultType = null,
    )
