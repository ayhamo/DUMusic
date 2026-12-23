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
