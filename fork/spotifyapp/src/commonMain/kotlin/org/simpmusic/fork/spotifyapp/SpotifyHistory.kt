/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import com.maxrave.domain.data.model.browse.album.Track
import kotlinx.coroutines.flow.StateFlow

/** The listening history from Spotify's data download, brought into SimpMusic's statistics. */
interface SpotifyHistory {
    val state: StateFlow<HistoryState>

    /** Reads the counts again; songs are looked up in the background. */
    suspend fun refresh()

    /** Imports the picked files. Goes on when the screen is left. */
    fun import(uris: List<String>)

    /** Takes a whole import back out of the statistics. */
    fun undo(importId: Long)

    /** Songs that aren't counted because YouTube Music has nothing or only something similar, the most played first. */
    suspend fun unmatched(): List<UnmatchedSong>
}

data class HistoryState(
    /** Set while files are read. */
    val reading: HistoryReport? = null,
    /** The import being taken back. */
    val undoing: Long? = null,
    /** What just happened, until the next import. */
    val outcome: Outcome? = null,
    /** The newest first. */
    val imports: List<HistoryImportInfo> = emptyList(),
    /** Different songs still to be looked up. */
    val songsToFind: Int = 0,
) {
    enum class Outcome { Imported, NothingNew, NoHistory, Failed, Undone, UndoFailed }

    val busy: Boolean get() = reading != null || undoing != null
}

data class HistoryReport(
    val read: Int = 0,
    val added: Int = 0,
    val alreadyThere: Int = 0,
    val ignored: Int = 0,
    val damagedFiles: List<String> = emptyList(),
)

data class HistoryImportInfo(
    val id: Long,
    val startedAtMs: Long,
    val files: String,
    val report: HistoryReport,
    /** In the statistics. */
    val counted: Int,
    /** Found, but shorter than what SimpMusic counts as a play. */
    val tooShort: Int,
    /** Their song isn't found, or not yet. */
    val waiting: Int,
)

data class UnmatchedSong(val key: String, val title: String, val artists: String, val plays: Int, val guess: Track?)
