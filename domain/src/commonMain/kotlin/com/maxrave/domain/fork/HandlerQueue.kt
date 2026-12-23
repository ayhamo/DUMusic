/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** SimpMusic's queue, as [QueueUndo] uses it. */
class HandlerQueue(
    private val handler: MediaPlayerHandler,
) : EditableQueue {
    override val tracks: Flow<List<Track>> = handler.queueData.map { it?.data?.listTracks.orEmpty() }.distinctUntilChanged()

    override fun playingAt(): Int = handler.currentOrderIndex()

    override fun playerSize(): Int = handler.player.mediaItemCount

    override suspend fun insertNext(song: Track) = handler.playNext(song)

    override fun remove(at: Int) = handler.removeMediaItem(at)

    override suspend fun move(
        from: Int,
        to: Int,
    ) = handler.swap(from, to)
}
