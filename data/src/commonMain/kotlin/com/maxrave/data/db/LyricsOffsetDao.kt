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
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.maxrave.domain.data.entities.LyricsOutputOffsetEntity
import com.maxrave.domain.data.entities.LyricsSongOffsetEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LyricsOffsetDao {
    @Query("SELECT offsetMs FROM lyrics_song_offset WHERE videoId = :videoId")
    fun songOffset(videoId: String): Flow<Int?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSongOffset(offset: LyricsSongOffsetEntity)

    @Query("DELETE FROM lyrics_song_offset WHERE videoId = :videoId")
    suspend fun deleteSongOffset(videoId: String)

    @Query("SELECT * FROM lyrics_output_offset")
    fun outputOffsets(): Flow<List<LyricsOutputOffsetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveOutputOffset(offset: LyricsOutputOffsetEntity)

    @Query("DELETE FROM lyrics_output_offset WHERE outputKey = :outputKey")
    suspend fun deleteOutputOffset(outputKey: String)
}
