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

package com.maxrave.data.fork

import com.maxrave.common.LOCAL_PLAYLIST_ID_SAVED_QUEUE
import com.maxrave.data.db.SavedQueueDao
import com.maxrave.domain.data.entities.SavedQueueEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.extension.toGenericMediaItem
import com.maxrave.domain.fork.SavedQueues
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.handler.PlaylistType
import com.maxrave.domain.mediaservice.handler.QueueData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal class SavedQueuesImpl(
    private val dao: SavedQueueDao,
    private val handler: MediaPlayerHandler,
) : SavedQueues {
    /** Not a screen's: the sheet closes on the tap that starts a queue. The Android player wants the main thread. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override val all: Flow<List<SavedQueueEntity>> = dao.all().flowOn(Dispatchers.IO)

    override fun saveCurrent() {
        val queue =
            savedQueueOf(
                tracks = handler.queueData.value?.data?.listTracks.orEmpty(),
                index = handler.currentOrderIndex(),
                positionMs = handler.getProgress(),
            ) ?: return
        scope.launch(Dispatchers.IO) {
            dao.insert(queue)
            dao.keepNewest(SavedQueues.LIMIT)
        }
    }

    override fun play(queue: SavedQueueEntity) {
        scope.launch { load(queue) }
    }

    override fun delete(queue: SavedQueueEntity) {
        scope.launch(Dispatchers.IO) { dao.delete(queue.id) }
    }

    private suspend fun load(queue: SavedQueueEntity) {
        val track = queue.listTrack.getOrNull(queue.trackIndex) ?: return
        // The songs were saved in the order they played, so a new shuffle would lose the place.
        handler.player.shuffleModeEnabled = false
        handler.setQueueData(
            QueueData.Data(
                listTracks = queue.listTrack,
                firstPlayedTrack = track,
                playlistId = LOCAL_PLAYLIST_ID_SAVED_QUEUE,
                playlistName = queue.name,
                playlistType = PlaylistType.PLAYLIST,
            ),
        )
        handler.onSongChosen(track.videoId)
        handler.onStartsAtOwnPosition(track.videoId)
        // Silent until it stands at the saved second, and playing before the queue behind it is loaded.
        handler.addMediaItem(track.toGenericMediaItem(), playWhenReady = false)
        awaitOnly(track.videoId)
        handler.player.seekTo(0, queue.positionMs)
        handler.player.playWhenReady = true
        handler.loadPlaylistOrAlbum(queue.trackIndex)
    }

    /** The PC player takes its new song on its own thread. */
    private suspend fun awaitOnly(videoId: String) {
        withTimeoutOrNull(PLAYER_TIMEOUT_MS) {
            while (handler.player.mediaItemCount != 1 || handler.player.currentMediaItem?.mediaId != videoId) delay(20)
        }
    }

    private companion object {
        const val PLAYER_TIMEOUT_MS = 3_000L
    }
}

/** The queue as it is saved, named after the song it stands on. Null when it is empty. */
internal fun savedQueueOf(
    tracks: List<Track>,
    index: Int,
    positionMs: Long,
): SavedQueueEntity? {
    if (tracks.isEmpty()) return null
    val at = index.coerceIn(tracks.indices)
    return SavedQueueEntity(
        name = tracks[at].title,
        listTrack = tracks.toList(),
        trackIndex = at,
        // An index the player does not know yet belongs to no song, so neither does the position.
        positionMs = if (at == index) positionMs.coerceAtLeast(0) else 0,
    )
}
