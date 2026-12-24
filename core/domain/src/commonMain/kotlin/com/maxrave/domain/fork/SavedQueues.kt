/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.data.entities.SavedQueueEntity
import kotlinx.coroutines.flow.Flow

/** Queues put aside, to come back to at the same second. */
interface SavedQueues {
    /** Newest first. */
    val all: Flow<List<SavedQueueEntity>>

    /** Puts a copy of the queue aside. Nothing happens when it is empty. */
    fun saveCurrent()

    /** Plays [queue] in place of the current one, from the second it was left at. */
    fun play(queue: SavedQueueEntity)

    fun delete(queue: SavedQueueEntity)

    companion object {
        /** The oldest one goes when another is saved. */
        const val LIMIT = 20
    }
}
