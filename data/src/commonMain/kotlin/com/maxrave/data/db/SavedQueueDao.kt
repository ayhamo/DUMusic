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

package com.maxrave.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.maxrave.domain.data.entities.SavedQueueEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedQueueDao {
    @Query("SELECT * FROM saved_queue ORDER BY id DESC")
    fun all(): Flow<List<SavedQueueEntity>>

    @Insert
    suspend fun insert(queue: SavedQueueEntity)

    @Query("DELETE FROM saved_queue WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM saved_queue WHERE id NOT IN (SELECT id FROM saved_queue ORDER BY id DESC LIMIT :limit)")
    suspend fun keepNewest(limit: Int)
}
