/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork.addons

import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.repository.SongRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.firstOrNull

/** @param handler asked for late: it is made with the player that asks here. */
class MarkedExplicit(private val songs: SongRepository, private val handler: () -> MediaPlayerHandler) {
    /** True where YouTube Music shows its E. Without one nothing is known, so never false. */
    suspend fun of(videoId: String): Boolean? =
        try {
            // A song still to come is in the queue before it is in the library.
            val marked =
                handler().queueData.value?.data?.listTracks?.any { it.videoId == videoId && it.isExplicit } == true ||
                    songs.getSongById(videoId).firstOrNull()?.isExplicit == true
            true.takeIf { marked }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
}
