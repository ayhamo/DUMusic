/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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

    /** What stays out of the statistics until the user picks a song, the most played first. */
    suspend fun unplaced(): List<UnplacedSong> {
        val waiting = store.waitingSongs()
        if (waiting.isEmpty()) return emptyList()
        // The ones not found first: a song that a search moves to the unsure ones in between is then in both, not in neither.
        return (matcher.notFound() + matcher.unsure()).associateBy { it.key }.values
            .mapNotNull { match -> waiting[match.key]?.let { UnplacedSong(match, it) } }
            .sortedWith(compareByDescending<UnplacedSong> { it.plays }.thenBy { it.match.key })
    }

    private companion object {
        const val CHUNK = 500
        const val LATER_MS = 15 * MINUTE_MS
    }
}
