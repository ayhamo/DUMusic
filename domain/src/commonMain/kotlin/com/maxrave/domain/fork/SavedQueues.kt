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
