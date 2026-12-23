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
package org.simpmusic.fork.spotify.history

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone
import org.simpmusic.fork.spotify.JobScheduler
import org.simpmusic.fork.spotify.MINUTE_MS
import org.simpmusic.fork.spotify.SpotifyJob
import org.simpmusic.fork.spotify.Time
import org.simpmusic.fork.spotify.match.Certainty
import org.simpmusic.fork.spotify.match.SongMatch
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.model.YouTubeSong

data class HistoryStatus(
    val counted: Int,
    val tooShort: Int,
    /** Plays whose song isn't found (yet). */
    val waiting: Int,
    /** Songs still to be looked up. */
    val songsToFind: Int,
)

/** A song from the history that YouTube Music doesn't have, or has only something similar to. */
data class UnplacedSong(val match: SongMatch, val plays: Int)

/** Finds the songs of imported plays and moves the plays into the statistics, a few songs per run. */
class HistoryPlacer(
    private val store: ImportedPlayStore,
    private val matcher: SongMatcher,
    private val history: PlaybackHistory,
    private val scheduler: JobScheduler,
    private val time: Time = Time(),
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    private val placing = Mutex()

    /** Looks up to [songs] songs up, the most played first. Schedules itself again while there are more. */
    suspend fun run(songs: Int = 200) {
        val waiting = store.waitingSongs().entries.sortedByDescending { it.value }.map { it.key }
        waiting.chunked(CHUNK).forEach { keys -> matcher.get(keys).values.forEach { placeIfSure(it) } }
        val lookedUp = try {
            matcher.findDue(waiting, songs) { placeIfSure(it) }
        } catch (e: Exception) {
            scheduler.runAt(SpotifyJob.PlaceHistory, time.now() + LATER_MS)
            throw e
        }
        if (lookedUp == songs) scheduler.runAt(SpotifyJob.PlaceHistory, time.now() + MINUTE_MS)
    }

    private suspend fun placeIfSure(match: SongMatch) {
        if (match.certainty != Certainty.Sure) return
        placing.withLock {
            // Read again: the user may have corrected it meanwhile.
            val song = matcher.get(listOf(match.key))[match.key]?.takeIf { it.certainty == Certainty.Sure }?.song ?: return
            place(store.ofSong(match.key).filter { it.state == ImportedPlay.State.Waiting }, song)
        }
    }

    /** The statistics first: when it stops in between, the next run writes the same plays again under the same ids. */
    private suspend fun place(plays: List<ImportedPlay>, song: YouTubeSong) = plays.chunked(CHUNK).forEach { some ->
        val events = some.associateWith { PlaybackEvent.of(it, song, zone()) }
        val dropped = some.filter { events[it] == null && it.state == ImportedPlay.State.Counted }
        if (dropped.isNotEmpty()) history.remove(dropped.map { it.id })
        events.values.filterNotNull().let { if (it.isNotEmpty()) history.put(it) }
        store.put(some.map { it.copy(state = if (events[it] == null) ImportedPlay.State.TooShort else ImportedPlay.State.Counted) })
    }

    /** The user's correction. Plays already in the statistics move to [song], or leave them when it is null. */
    suspend fun moveTo(songKey: String, song: YouTubeSong?) {
        matcher.choose(songKey, song)
        placing.withLock {
            val plays = store.ofSong(songKey)
            if (song != null) return@withLock place(plays, song)
            val counted = plays.filter { it.state == ImportedPlay.State.Counted }
            if (counted.isNotEmpty()) history.remove(counted.map { it.id })
            store.put(plays.map { it.copy(state = ImportedPlay.State.Waiting) })
        }
    }

    suspend fun status(): HistoryStatus {
        val waiting = store.waitingSongs()
        return HistoryStatus(
            counted = store.count(ImportedPlay.State.Counted),
            tooShort = store.count(ImportedPlay.State.TooShort),
            waiting = waiting.values.sum(),
            songsToFind = waiting.keys.chunked(CHUNK).sumOf { keys -> matcher.get(keys).values.count { it.certainty == Certainty.Pending } },
        )
    }

    /** What stays out of the statistics until the user picks a song, the most played first. */
    suspend fun unplaced(): List<UnplacedSong> {
        val waiting = store.waitingSongs()
        return waiting.keys.chunked(CHUNK)
            .flatMap { matcher.get(it).values }
            .filter { it.certainty == Certainty.None || it.certainty == Certainty.Unsure }
            .map { UnplacedSong(it, waiting.getValue(it.key)) }
            .sortedByDescending { it.plays }
    }

    private companion object {
        const val CHUNK = 500
        const val LATER_MS = 15 * MINUTE_MS
    }
}
