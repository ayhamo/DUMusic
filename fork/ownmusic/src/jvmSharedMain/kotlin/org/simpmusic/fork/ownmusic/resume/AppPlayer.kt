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
package org.simpmusic.fork.ownmusic.resume

import com.maxrave.domain.data.entities.SavedQueueEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.fork.SavedQueues
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

/** Which song it is, and whether it plays. */
internal data class Moment(val songId: String?, val isPlaying: Boolean)

/** Songs in the order they play, and where in them the player stands. */
internal data class QueueNow(val ids: List<String>, val index: Int, val positionMs: Long)

/** What [ContinueElsewhere] needs of the app's player. */
internal interface QueuePlayer {
    val moments: Flow<Moment>

    suspend fun now(): QueueNow

    /** Puts the queue that is here among the saved ones and plays [tracks] in its place. */
    suspend fun replace(tracks: List<Track>, index: Int, positionMs: Long)
}

/** The Android player wants the main thread. */
internal class AppPlayer(private val handler: MediaPlayerHandler, private val saved: SavedQueues) : QueuePlayer {
    override val moments: Flow<Moment> =
        combine(handler.nowPlaying, handler.controlState) { song, control -> Moment(song?.mediaId, control.isPlaying) }.distinctUntilChanged()

    override suspend fun now(): QueueNow = withContext(Dispatchers.Main) {
        QueueNow(handler.queueData.value?.data?.listTracks.orEmpty().map { it.videoId }, handler.currentOrderIndex(), handler.getProgress())
    }

    override suspend fun replace(tracks: List<Track>, index: Int, positionMs: Long) = withContext(Dispatchers.Main) {
        saved.saveCurrent()
        saved.play(SavedQueueEntity(name = tracks[index].title, listTrack = tracks, trackIndex = index, positionMs = positionMs))
    }
}
