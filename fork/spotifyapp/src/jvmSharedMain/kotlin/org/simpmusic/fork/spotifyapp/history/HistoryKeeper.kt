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
package org.simpmusic.fork.spotifyapp.history

import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.simpmusic.fork.spotify.JobScheduler
import org.simpmusic.fork.spotify.SpotifyJob
import org.simpmusic.fork.spotify.history.HistoryImport
import org.simpmusic.fork.spotify.history.HistoryPlacer
import org.simpmusic.fork.spotify.history.ImportReport
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.model.YouTubeSong
import org.simpmusic.fork.spotifyapp.HistoryReport
import org.simpmusic.fork.spotifyapp.HistoryState
import org.simpmusic.fork.spotifyapp.HistoryState.Outcome
import org.simpmusic.fork.spotifyapp.SpotifyHistory
import org.simpmusic.fork.spotifyapp.UnmatchedSong
import org.simpmusic.fork.spotifyapp.store.SavedPlays
import org.simpmusic.fork.spotifyapp.youtube.toTrack

/** Runs imports, their undoing, and the background search for their songs, so that they don't get in each other's way. */
class HistoryKeeper(
    private val plays: SavedPlays,
    private val statistics: Statistics,
    private val matcher: SongMatcher,
    private val scheduler: JobScheduler,
    private val files: PickedFiles,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) : SpotifyHistory {
    private val placer = HistoryPlacer(plays, matcher, statistics, scheduler)

    /** Held by whoever imports or undoes. */
    private val importing = Mutex()

    /** Held while plays are moved in or out of the statistics by the user's hand. */
    private val editing = Mutex()

    @Volatile
    private var placing: Job? = null

    private val _state = MutableStateFlow(HistoryState())
    override val state: StateFlow<HistoryState> = _state

    override suspend fun refresh() {
        val imports = plays.imports()
        val songsToFind = plays.songsToFind()
        _state.update { it.copy(imports = imports, songsToFind = songsToFind) }
    }

    override fun import(uris: List<String>) {
        if (uris.isEmpty()) return
        start(HistoryState(reading = HistoryReport()), Outcome.Failed) { importNow(uris) }
    }

    override fun undo(importId: Long) = start(HistoryState(undoing = importId), Outcome.UndoFailed) { undoNow(importId) }

    /** One at a time: a second tap does nothing. */
    private fun start(state: HistoryState, ifItFails: Outcome, work: suspend () -> Outcome) {
        if (!importing.tryLock()) return
        _state.update { state.copy(imports = it.imports, songsToFind = it.songsToFind) }
        scope.launch {
            var outcome = ifItFails
            try {
                outcome = work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, "$ifItFails: ${e.javaClass.simpleName}")
            } finally {
                importing.unlock()
                _state.update { it.copy(reading = null, undoing = null, outcome = outcome) }
            }
            refresh()
        }
    }

    private suspend fun importNow(uris: List<String>): Outcome {
        val picked = uris.map(files::open)
        val id = plays.startImport(now(), picked.joinToString(", ") { it.name })
        var last = ImportReport()
        try {
            last = HistoryImport(plays.adding(id), matcher, scheduler).import(picked) { report ->
                last = report
                _state.update { it.copy(reading = report.shown()) }
            }
        } finally {
            // Also after a failure: what was read until then stays, and can be undone.
            if (last.added > 0) plays.report(id, last) else plays.removeImport(id)
        }
        return when {
            last.added > 0 -> Outcome.Imported
            last.foundHistory -> Outcome.NothingNew
            else -> Outcome.NoHistory
        }
    }

    private suspend fun undoNow(importId: Long): Outcome = editing.withLock {
        // The search could otherwise write a play into the statistics that was just taken out.
        placing?.cancelAndJoin()
        while (true) {
            val some = plays.idsOf(importId, limit = 500)
            if (some.isEmpty()) break
            // The statistics first: when it stops in between, the undo can be repeated.
            statistics.remove(some)
            plays.remove(some)
        }
        plays.removeImport(importId)
        statistics.removeUnusedSongs()
        if (plays.waitingSongs().isNotEmpty()) scheduler.runAt(SpotifyJob.PlaceHistory, now())
        Outcome.Undone
    }

    /** [SpotifyJob.PlaceHistory]. */
    suspend fun place() {
        val run = editing.withLock { scope.async { placer.run() }.also { placing = it } }
        try {
            run.await()
        } finally {
            run.cancel()
        }
        refresh()
    }

    /** The user's choice for a song, for playlists and the history alike. */
    suspend fun choose(songKey: String, song: YouTubeSong?) = editing.withLock { placer.moveTo(songKey, song) }

    override suspend fun unmatched(): List<UnmatchedSong> = placer.unplaced().map {
        UnmatchedSong(it.match.key, it.match.title, it.match.artists.joinToString(", "), it.plays, it.match.song?.toTrack())
    }

    private fun ImportReport.shown() = HistoryReport(read, added, alreadyThere, ignored, damagedFiles)

    private companion object {
        const val TAG = "SpotifyHistory"
    }
}
