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
package org.simpmusic.fork.spotifyapp.store

import androidx.sqlite.SQLiteStatement
import org.simpmusic.fork.spotify.history.ImportReport
import org.simpmusic.fork.spotify.history.ImportedPlay
import org.simpmusic.fork.spotify.history.ImportedPlayStore
import org.simpmusic.fork.spotifyapp.HistoryImportInfo
import org.simpmusic.fork.spotifyapp.HistoryReport

/** The imported plays, each with the import that brought it. */
class SavedPlays(private val database: SpotifyDatabase) : ImportedPlayStore {
    override suspend fun between(fromMs: Long, toMs: Long) = plays("endedAtMs BETWEEN ? AND ?", fromMs, toMs)

    override suspend fun ofSong(songKey: String) = plays("songKey = ?", songKey)

    /** Changes plays that are here. New ones come through [adding]; one an undo removed doesn't come back. */
    override suspend fun put(plays: List<ImportedPlay>) = database.change {
        plays.forEach { run("UPDATE play SET state = ? WHERE id = ?", it.state.name, it.id) }
    }

    override suspend fun waitingSongs(): Map<String, Int> = database.read {
        query("SELECT songKey, COUNT(*) FROM play WHERE state = ? GROUP BY songKey", Waiting) { it.getText(0) to it.getLong(1).toInt() }.toMap()
    }

    override suspend fun count(state: ImportedPlay.State): Int = database.read {
        query("SELECT COUNT(*) FROM play WHERE state = ?", state.name) { it.getLong(0).toInt() }.single()
    }

    /** This store for the import [importId]: what it puts belongs to that import. */
    fun adding(importId: Long): ImportedPlayStore = object : ImportedPlayStore by this {
        override suspend fun put(plays: List<ImportedPlay>) = database.change {
            plays.forEach {
                run(
                    "INSERT INTO play (id, importId, songKey, nameKey, endedAtMs, playedMs, toTheSecond, state) VALUES (${marks(8)}) " +
                        "ON CONFLICT (id) DO UPDATE SET state = excluded.state",
                    it.id, importId, it.songKey, it.nameKey, it.endedAtMs, it.playedMs, it.toTheSecond, it.state.name,
                )
            }
        }
    }

    suspend fun startImport(atMs: Long, files: String): Long = database.change {
        // Left by an import that was stopped before it had anything.
        run("DELETE FROM history_import WHERE id NOT IN (SELECT importId FROM play)")
        run("INSERT INTO history_import (startedAtMs, files) VALUES (?, ?)", atMs, files)
        query("SELECT last_insert_rowid()") { it.getLong(0) }.single()
    }

    suspend fun report(importId: Long, report: ImportReport) = database.change {
        run(
            "UPDATE history_import SET read = ?, alreadyThere = ?, ignored = ?, damaged = ? WHERE id = ?",
            report.read, report.alreadyThere, report.ignored, report.damagedFiles.joinToString("\n"), importId,
        )
    }

    suspend fun imports(): List<HistoryImportInfo> = database.read {
        val counts = query("SELECT importId, state, COUNT(*) FROM play GROUP BY importId, state") {
            (it.getLong(0) to it.getText(1)) to it.getLong(2).toInt()
        }.toMap()
        query("SELECT id, startedAtMs, files, read, alreadyThere, ignored, damaged FROM history_import ORDER BY id DESC") {
            val id = it.getLong(0)
            fun plays(state: ImportedPlay.State) = counts[id to state.name] ?: 0
            val counted = plays(ImportedPlay.State.Counted)
            val tooShort = plays(ImportedPlay.State.TooShort)
            val waiting = plays(ImportedPlay.State.Waiting)
            val report = HistoryReport(
                read = it.getLong(3).toInt(),
                added = counted + tooShort + waiting,
                alreadyThere = it.getLong(4).toInt(),
                ignored = it.getLong(5).toInt(),
                damagedFiles = it.getText(6).split("\n").filter(String::isNotEmpty),
            )
            HistoryImportInfo(id, it.getLong(1), it.getText(2), report, counted, tooShort, waiting)
        }
    }

    /** Songs of waiting plays that no search has looked for yet. */
    suspend fun songsToFind(): Int = database.read {
        query(
            "SELECT COUNT(DISTINCT play.songKey) FROM play JOIN song_match ON song_match.songKey = play.songKey " +
                "WHERE play.state = ? AND song_match.certainty = 'Pending'",
            Waiting,
        ) { it.getLong(0).toInt() }.single()
    }

    /** Some of the import's plays. */
    suspend fun idsOf(importId: Long, limit: Int): List<String> =
        database.read { query("SELECT id FROM play WHERE importId = ? LIMIT ?", importId, limit) { it.getText(0) } }

    suspend fun remove(ids: List<String>) = database.change { run("DELETE FROM play WHERE id IN (${marks(ids.size)})", *ids.toTypedArray()) }

    suspend fun removeImport(importId: Long) = database.change { run("DELETE FROM history_import WHERE id = ?", importId) }

    private suspend fun plays(where: String, vararg values: Any): List<ImportedPlay> = database.read {
        query("SELECT id, songKey, nameKey, endedAtMs, playedMs, toTheSecond, state FROM play WHERE $where ORDER BY endedAtMs", *values, row = ::play)
    }

    private fun play(row: SQLiteStatement) = ImportedPlay(
        id = row.getText(0),
        songKey = row.getText(1),
        nameKey = row.getText(2),
        endedAtMs = row.getLong(3),
        playedMs = row.getLong(4),
        toTheSecond = row.getLong(5) != 0L,
        state = ImportedPlay.State.valueOf(row.getText(6)),
    )

    private companion object {
        val Waiting = ImportedPlay.State.Waiting.name
    }
}
