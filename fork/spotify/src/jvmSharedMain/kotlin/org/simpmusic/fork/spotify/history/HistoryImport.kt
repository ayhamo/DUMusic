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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import org.simpmusic.fork.spotify.HOUR_MS
import org.simpmusic.fork.spotify.JobScheduler
import org.simpmusic.fork.spotify.SpotifyJob
import org.simpmusic.fork.spotify.Time
import org.simpmusic.fork.spotify.match.SongMatch
import org.simpmusic.fork.spotify.match.SongMatcher
import java.io.IOException

data class ImportReport(
    /** Plays of songs in the download. */
    val read: Int = 0,
    val added: Int = 0,
    /** Imported before, or in the download twice. */
    val alreadyThere: Int = 0,
    /** Only skipped through, or impossibly long. */
    val ignored: Int = 0,
    /** Files that ended early or aren't readable. What came before the damage was imported. */
    val damagedFiles: List<String> = emptyList(),
    /** False when the picked files hold no music history at all. */
    val foundHistory: Boolean = false,
)

/**
 * Reads Spotify's data download, without the network. The plays reach the statistics later, when [HistoryPlacer] has
 * found their songs. Importing again, or stopping halfway and starting over, counts nothing twice.
 */
class HistoryImport(
    private val store: ImportedPlayStore,
    private val matcher: SongMatcher,
    private val scheduler: JobScheduler,
    private val time: Time = Time(),
) {
    private val importing = Mutex()

    suspend fun import(files: List<DownloadFile>, onProgress: (ImportReport) -> Unit = {}): ImportReport = importing.withLock {
        withContext(Dispatchers.IO) {
            val run = Run(onProgress)
            // The extended history first: it is the more exact one where both have a play.
            HistoryKind.entries.forEach { kind -> files.forEach { run.read(it, kind) } }
            run.noteLengths()
            if (store.waitingSongs().isNotEmpty()) scheduler.runAt(SpotifyJob.PlaceHistory, time.now())
            run.report
        }
    }

    private inner class Run(private val onProgress: (ImportReport) -> Unit) {
        var report = ImportReport()
            private set
        private val known = KnownPlays(store)
        private val batch = ArrayList<HistoryPlay>()
        private val fullPlays = HashMap<String, MutableList<Long>>()
        private val songs = HashMap<String, SongMatch>()

        suspend fun read(file: DownloadFile, kind: HistoryKind) = guarded(file.name) {
            DownloadReader.forEach(file, kind) { name, plays ->
                report = report.copy(foundHistory = true)
                guarded(name) {
                    for (play in plays) {
                        batch += play
                        if (batch.size >= BATCH) save()
                    }
                }
                save()
            }
        }

        private suspend fun guarded(name: String, read: suspend () -> Unit) = try {
            read()
        } catch (_: SerializationException) {
            damaged(name)
        } catch (_: IOException) {
            damaged(name)
        }

        private fun damaged(name: String) {
            report = report.copy(damagedFiles = (report.damagedFiles + name).distinct())
        }

        private suspend fun save() {
            currentCoroutineContext().ensureActive()
            val rows = batch.toList().also { batch.clear() }
            val heard = rows.filter { it.playedMs in SHORTEST_MS..LONGEST_MS }.map { it to ImportedPlay.of(it) }
            val matches = heard.map { (row, play) -> SongMatch(play.songKey, row.title, listOf(row.artist), row.album) }.distinctBy { it.key }
            matches.forEach { songs.putIfAbsent(it.key, it) }
            heard.forEach { (row, play) -> if (row.full) fullPlays.getOrPut(play.songKey, ::ArrayList) += row.playedMs }

            matcher.rememberAll(matches)
            val fresh = known.newOnes(heard.map { it.second })
            store.put(fresh)
            report = report.copy(
                read = report.read + rows.size,
                added = report.added + fresh.size,
                alreadyThere = report.alreadyThere + heard.size - fresh.size,
                ignored = report.ignored + rows.size - heard.size,
            )
            onProgress(report)
        }

        /** The middle one of a song's full plays: a lower limit for its length, whatever was rewound or cross-faded. */
        suspend fun noteLengths() = fullPlays.entries.chunked(BATCH).forEach { some ->
            matcher.rememberAll(some.map { (key, lengths) -> songs.getValue(key).copy(atLeastMs = lengths.sorted()[(lengths.size - 1) / 2]) })
        }
    }

    private companion object {
        const val BATCH = 500

        /** SimpMusic counts a play from a fifth of the song on, which no song reaches in less. */
        const val SHORTEST_MS = 5_000L

        /** Longer is a clock fault. */
        const val LONGEST_MS = 6 * HOUR_MS
    }
}
