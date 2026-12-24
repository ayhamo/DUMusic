/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.data.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/** How much later one song's lyrics are shown, on top of the offset for all songs. Kept apart from `lyrics`, whose rows are replaced on every play. */
@Entity(tableName = "lyrics_song_offset")
data class LyricsSongOffsetEntity(
    @PrimaryKey(autoGenerate = false) val videoId: String,
    val offsetMs: Int,
)

/** The same for one audio output, under the key the player gives the device (`AudioOutput.key`). */
@Entity(tableName = "lyrics_output_offset")
data class LyricsOutputOffsetEntity(
    @PrimaryKey(autoGenerate = false) val outputKey: String,
    val offsetMs: Int,
)
