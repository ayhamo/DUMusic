/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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

    @Query("SELECT * FROM saved_queue ORDER BY id DESC LIMIT 1")
    suspend fun newest(): SavedQueueEntity?

    @Insert
    suspend fun insert(queue: SavedQueueEntity)

    @Query("DELETE FROM saved_queue WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM saved_queue WHERE id NOT IN (SELECT id FROM saved_queue ORDER BY id DESC LIMIT :limit)")
    suspend fun keepNewest(limit: Int)
}
