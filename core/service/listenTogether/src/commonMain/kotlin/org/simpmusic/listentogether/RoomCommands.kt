/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.listentogether

import kotlinx.coroutines.Job

/** What the playback bridge asks of [ListenTogetherSession]. An interface, so the bridge can be tested without a socket. */
interface RoomCommands {
    /** False until the server's clock is known. */
    val clockKnown: Boolean

    /**
     * Whether [positionAt] can add the time gone by while the room plays. That needs the clock and the
     * time of the last command, which is missing when its sender had no clock yet.
     */
    val positionKnown: Boolean

    fun positionAt(
        position: Long,
        isPlaying: Boolean,
    ): Long

    fun sendPlaybackAction(
        action: String,
        trackId: String,
        position: Long,
        trackInfo: TrackInfo?,
        queue: List<TrackInfo> = emptyList(),
        queueTitle: String = "",
    ): Job

    fun sendQueue(
        tracks: List<TrackInfo>,
        queueTitle: String,
    ): Job

    fun reportBufferReady(trackId: String): Job

    /** Ends [ListenTogetherState.takingOver] of that [entry]. */
    fun finishTakeover(entry: Int)
}
