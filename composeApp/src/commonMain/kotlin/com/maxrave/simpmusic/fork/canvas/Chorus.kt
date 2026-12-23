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
package com.maxrave.simpmusic.fork.canvas

import com.maxrave.domain.data.entities.LyricsEntity
import com.maxrave.domain.repository.LyricsCanvasRepository
import com.maxrave.fork.canvas.BestPart
import com.maxrave.fork.canvas.TimedLine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** A song's synced lyrics as saved on this device. Nothing is fetched for them here. */
class Chorus(
    private val repository: LyricsCanvasRepository,
) {
    fun lines(songId: String): Flow<List<TimedLine>> = repository.getSavedLyrics(songId).map { it?.timedLines().orEmpty() }

    suspend fun startMs(
        songId: String,
        durationMs: Long,
    ): Long? = BestPart.chorusMs(lines(songId).first(), durationMs)

    private fun LyricsEntity.timedLines(): List<TimedLine> =
        if (error || syncType == null || syncType == "UNSYNCED") {
            emptyList()
        } else {
            lines.orEmpty().mapNotNull { line -> line.startTimeMs.toLongOrNull()?.let { TimedLine(it, line.words) } }
        }
}
