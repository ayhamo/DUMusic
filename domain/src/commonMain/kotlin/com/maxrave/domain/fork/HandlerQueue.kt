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
