/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.common.fork.isOwnSong
import kotlinx.coroutines.Job
import org.simpmusic.listentogether.PlaybackActions
import org.simpmusic.listentogether.RoomCommands
import org.simpmusic.listentogether.TrackInfo

/**
 * What a host tells the room, without their own music: nobody else can play it, and its key holds a
 * file's path or a server's name. The room waits, paused, until the host plays a YouTube song again.
 *
 * [playing] is the id of the song the host is on.
 */
internal class RoomPrivacy(
    private val room: RoomCommands,
    private val playing: () -> String?,
) : RoomCommands by room {
    override fun sendPlaybackAction(
        action: String,
        trackId: String,
        position: Long,
        trackInfo: TrackInfo?,
        queue: List<TrackInfo>,
        queueTitle: String,
    ): Job =
        when {
            action == PlaybackActions.CHANGE_TRACK && isOwnSong(trackId) ->
                room.sendPlaybackAction(PlaybackActions.PAUSE, trackId = "", position = 0L, trackInfo = null)

            action != PlaybackActions.CHANGE_TRACK && isOwnSong(playing()) -> nothing()

            else -> room.sendPlaybackAction(action, trackId, position, trackInfo, queue.shared(), queueTitle)
        }

    override fun sendQueue(
        tracks: List<TrackInfo>,
        queueTitle: String,
    ): Job = tracks.shared().let { if (it.isEmpty()) nothing() else room.sendQueue(it, queueTitle) }

    private fun List<TrackInfo>.shared() = filterNot { isOwnSong(it.id) }

    private fun nothing(): Job = Job().apply { complete() }
}
