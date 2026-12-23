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
package com.maxrave.data.db

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.maxrave.domain.data.entities.LyricsOutputOffsetEntity
import com.maxrave.domain.data.entities.LyricsSongOffsetEntity
import com.maxrave.domain.data.entities.SavedQueueEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A database as each released version left it opens in this one, keeps its rows and takes offsets and saved queues. */
class LyricsOffsetMigrationTest {
    @Test
    fun everyReleasedVersionSince29Migrates() {
        for (version in 29..36) {
            val folder = File.createTempFile("offsets", "").apply { delete(); mkdirs() }
            try {
                val file = File(folder, "music.db").absolutePath
                createDatabase(file, version)
                check(file)
            } finally {
                folder.deleteRecursively()
            }
        }
    }

    private fun createDatabase(
        file: String,
        version: Int,
    ) {
        val schema =
            Json
                .parseToJsonElement(File("schemas/com.maxrave.data.db.MusicDatabase/$version.json").readText())
                .jsonObject
                .getValue("database")
                .jsonObject
        val connection = BundledSQLiteDriver().open(file)
        for (table in schema.getValue("entities").jsonArray.map { it.jsonObject }) {
            val name = table.text("tableName")
            connection.execSQL(table.text("createSql").replace("\${TABLE_NAME}", name))
            table["indices"]?.jsonArray?.forEach { connection.execSQL(it.jsonObject.text("createSql").replace("\${TABLE_NAME}", name)) }
        }
        schema["views"]?.jsonArray?.map { it.jsonObject }?.forEach {
            connection.execSQL(it.text("createSql").replace("\${VIEW_NAME}", it.text("viewName")))
        }
        schema.getValue("setupQueries").jsonArray.forEach { connection.execSQL(it.jsonPrimitive.content) }
        connection.execSQL("INSERT INTO search_history (`query`) VALUES ('kept')")
        connection.execSQL("PRAGMA user_version = $version")
        connection.close()
    }

    private fun check(file: String) =
        runBlocking {
            val database =
                Room
                    .databaseBuilder<MusicDatabase>(file)
                    .addTypeConverter(Converters())
                    .setDriver(BundledSQLiteDriver())
                    .build()
            try {
                val dao = database.getLyricsOffsetDao()
                assertNull(dao.songOffset("one").first())
                dao.saveSongOffset(LyricsSongOffsetEntity("one", 300))
                dao.saveSongOffset(LyricsSongOffsetEntity("one", -200))
                assertEquals(-200, dao.songOffset("one").first())
                dao.deleteSongOffset("one")
                assertNull(dao.songOffset("one").first())
                val buds = LyricsOutputOffsetEntity("bluetooth:Buds", 250)
                dao.saveOutputOffset(buds)
                assertEquals(listOf(buds), dao.outputOffsets().first())
                val queues = database.getSavedQueueDao()
                for (name in listOf("first", "second", "third")) {
                    queues.insert(SavedQueueEntity(name = name, listTrack = emptyList(), trackIndex = 0, positionMs = 73_000))
                }
                queues.keepNewest(2)
                assertEquals(listOf("third", "second"), queues.all().first().map { it.name })
                queues.delete(queues.all().first().first().id)
                assertEquals(listOf("second"), queues.all().first().map { it.name })
                assertEquals(listOf("kept"), database.getDatabaseDao().getSearchHistory().map { it.query })
            } finally {
                database.close()
            }
        }

    private fun JsonObject.text(name: String): String = getValue(name).jsonPrimitive.content
}
