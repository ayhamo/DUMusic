/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.repository.ListenTogetherRepository
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.concurrent.Volatile

/** Whether a Listen Together host leads this player. SponsorBlock would then run ahead of the room; the host's own skips arrive as seeks. */
internal object RoomGuest {
    @Volatile
    var follows = false
        private set

    suspend fun watch(repository: ListenTogetherRepository) =
        repository.room
            .map { it.inRoom && !it.isHost }
            .distinctUntilChanged()
            .collect { follows = it }
}
