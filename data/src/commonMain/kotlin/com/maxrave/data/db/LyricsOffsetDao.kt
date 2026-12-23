/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
