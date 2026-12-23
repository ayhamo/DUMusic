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

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * What the app remembers of Spotify, in a file of its own: an imported history can be 200,000 plays, which SimpMusic's
 * database has no table for. Opened when first used, so it doesn't exist for people who don't use Spotify.
 */
class SpotifyDatabase(private val file: File) {
    private val lock = Mutex()
    private var opened: SQLiteConnection? = null

    val exists: Boolean get() = file.exists()

    suspend fun <T> read(block: SQLiteConnection.() -> T): T =
        lock.withLock { withContext(Dispatchers.IO) { connection().block() } }

    /** All of [block]'s changes or none. */
    suspend fun <T> change(block: SQLiteConnection.() -> T): T = read {
        execSQL("BEGIN IMMEDIATE")
        try {
            block().also { execSQL("COMMIT") }
        } catch (e: Throwable) {
            execSQL("ROLLBACK")
            throw e
        }
    }

    suspend fun close() = lock.withLock {
        opened?.close()
        opened = null
    }

    private fun connection(): SQLiteConnection = opened ?: run {
        file.parentFile?.mkdirs()
        BundledSQLiteDriver().open(file.absolutePath).also {
            it.execSQL("PRAGMA journal_mode = WAL")
            Tables.forEach(it::execSQL)
            opened = it
        }
    }

    private companion object {
        val Tables = listOf(
            // SongMatch as JSON beside what is asked for.
            "CREATE TABLE IF NOT EXISTS song_match (songKey TEXT NOT NULL PRIMARY KEY, certainty TEXT NOT NULL, json TEXT NOT NULL)",
            "CREATE INDEX IF NOT EXISTS song_match_certainty ON song_match (certainty)",
            // Settings of the sync, its lists and reports.
            "CREATE TABLE IF NOT EXISTS note (name TEXT NOT NULL PRIMARY KEY, json TEXT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS history_import (id INTEGER PRIMARY KEY AUTOINCREMENT, startedAtMs INTEGER NOT NULL, files TEXT NOT NULL, " +
                "read INTEGER NOT NULL DEFAULT 0, alreadyThere INTEGER NOT NULL DEFAULT 0, ignored INTEGER NOT NULL DEFAULT 0, damaged TEXT NOT NULL DEFAULT '')",
            "CREATE TABLE IF NOT EXISTS play (id TEXT NOT NULL PRIMARY KEY, importId INTEGER NOT NULL, songKey TEXT NOT NULL, " +
                "nameKey TEXT NOT NULL, endedAtMs INTEGER NOT NULL, playedMs INTEGER NOT NULL, toTheSecond INTEGER NOT NULL, state TEXT NOT NULL)",
            "CREATE INDEX IF NOT EXISTS play_time ON play (endedAtMs)",
            "CREATE INDEX IF NOT EXISTS play_song ON play (songKey)",
            "CREATE INDEX IF NOT EXISTS play_state ON play (state, songKey)",
            "CREATE INDEX IF NOT EXISTS play_import ON play (importId, state)",
            // Songs only the import put into SimpMusic's database.
            "CREATE TABLE IF NOT EXISTS added_song (videoId TEXT NOT NULL PRIMARY KEY)",
        )
    }
}

/** Runs [sql] with [values], and reads each row of the answer. */
internal fun <T> SQLiteConnection.query(sql: String, vararg values: Any, row: (SQLiteStatement) -> T): List<T> =
    prepare(sql).use { statement ->
        statement.bind(values)
        buildList { while (statement.step()) add(row(statement)) }
    }

internal fun SQLiteConnection.run(sql: String, vararg values: Any) = prepare(sql).use { statement ->
    statement.bind(values)
    statement.step()
    Unit
}

private fun SQLiteStatement.bind(values: Array<out Any>) = values.forEachIndexed { index, value ->
    when (value) {
        is String -> bindText(index + 1, value)
        is Long -> bindLong(index + 1, value)
        is Int -> bindLong(index + 1, value.toLong())
        is Boolean -> bindLong(index + 1, if (value) 1 else 0)
        else -> throw IllegalArgumentException(value.javaClass.name)
    }
}

/** "?, ?, ?" */
internal fun marks(count: Int): String = List(count) { "?" }.joinToString()
