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
import com.maxrave.domain.data.model.browse.album.Track

/** A queue put aside: its songs in the order they played, the song it stood on and where in that song. */
@Entity(tableName = "saved_queue")
data class SavedQueueEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val listTrack: List<Track>,
    val trackIndex: Int,
    val positionMs: Long,
)
