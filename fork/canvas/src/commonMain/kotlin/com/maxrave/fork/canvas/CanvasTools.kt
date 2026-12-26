/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.repository.CacheRepository
import com.maxrave.domain.repository.LyricsCanvasRepository

/** The canvas and best part of one app, all over the same loop maker. [loops]: null where loops can't be made (iOS). */
class CanvasTools(
    store: DataStoreManager,
    repository: LyricsCanvasRepository,
    cache: CacheRepository,
    player: MediaPlayerHandler,
    loops: VideoLoops?,
    mayPrepare: () -> Boolean,
) {
    private val chorus = Chorus(repository)
    val settings = CanvasSettings(store)
    val canvas = SongCanvas(settings, store, repository, cache, chorus, loops)
    val bestParts = BestParts(settings, chorus, loops)
    val playing = PlayingCanvas(player, canvas, bestParts, mayPrepare)
}
