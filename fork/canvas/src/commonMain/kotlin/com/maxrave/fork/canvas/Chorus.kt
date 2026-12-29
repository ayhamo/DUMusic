/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import com.maxrave.domain.data.entities.LyricsEntity
import com.maxrave.domain.fork.SavedLyrics
import com.maxrave.domain.repository.LyricsCanvasRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** A song's synced lyrics as saved on this device. Nothing is fetched for them here. */
class Chorus(
    private val repository: LyricsCanvasRepository,
) {
    /** Read again whenever lyrics are saved, so it never ends. */
    fun lines(songId: String): Flow<List<TimedLine>> =
        SavedLyrics.changes.map { repository.getSavedLyrics(songId).first()?.timedLines().orEmpty() }.distinctUntilChanged()

    suspend fun startMs(
        songId: String,
        durationMs: Long,
    ): Long? = BestPart.chorusMs(lines(songId).first(), durationMs)

    private fun LyricsEntity.timedLines(): List<TimedLine> =
        if (error || syncType == null || syncType == "UNSYNCED") {
            emptyList()
        } else {
            lines.orEmpty().mapNotNull { line -> line.startTimeMs.toLongOrNull()?.let { TimedLine(it, sung(line.words)) } }
        }

    /** Word by word lyrics keep each word's time in the text, which would make every line another one. */
    private fun sung(words: String): String = words.replace(WORD_TIMES, " ").trim()

    private companion object {
        val WORD_TIMES = Regex("""\s*<\d{2,}:\d{2}\.\d{2,3}>\s*""")
    }
}
