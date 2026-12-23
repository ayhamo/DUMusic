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

package com.maxrave.data.fork

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.InputStream
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Databases as SQLite really writes them, made from the exported schemas. */
class BackupDatabaseTest {
    @Test
    fun `SimpMusic's versions up to 35 can be restored`() {
        assertTrue(canOpen(database(tablesOf = 29)))
        assertTrue(canOpen(database(tablesOf = 35)))
    }

    @Test
    fun `our versions can be restored`() {
        assertTrue(canOpen(database(tablesOf = 36)))
        assertTrue(canOpen(database(tablesOf = 37)))
    }

    @Test
    fun `SimpMusic's own later versions are refused`() {
        assertFalse(canOpen(database(tablesOf = 35, version = 36)))
        assertFalse(canOpen(database(tablesOf = 35, version = 37)))
        // Ours of 36, numbered 37: the saved queues are missing.
        assertFalse(canOpen(database(tablesOf = 36, version = 37)))
    }

    @Test
    fun `a version newer than this one is refused`() = assertFalse(canOpen(database(tablesOf = 37, version = 38)))

    @Test
    fun `a file that is no database is refused`() {
        assertFalse(canOpen(ByteArray(0)))
        assertFalse(canOpen(ByteArray(5_000) { 'a'.code.toByte() }))
    }

    @Test
    fun `it does not matter in which pieces the file arrives`() {
        val file = database(tablesOf = 37)
        val inSevens = file.inputStream()
        assertTrue(canOpenBackupDatabase { inSevens.read(it, 0, 7) })
    }

    private fun canOpen(file: ByteArray): Boolean {
        val stream: InputStream = file.inputStream()
        return canOpenBackupDatabase { stream.read(it) }
    }

    private fun database(
        tablesOf: Int,
        version: Int = tablesOf,
    ): ByteArray {
        val folder = File.createTempFile("backup", "").apply { delete(); mkdirs() }
        try {
            val file = File(folder, "music.db")
            val connection = BundledSQLiteDriver().open(file.absolutePath)
            val tables =
                Json
                    .parseToJsonElement(File("schemas/com.maxrave.data.db.MusicDatabase/$tablesOf.json").readText())
                    .jsonObject
                    .getValue("database")
                    .jsonObject
                    .getValue("entities")
                    .jsonArray
            for (table in tables.map { it.jsonObject }) {
                val name = table.getValue("tableName").jsonPrimitive.content
                connection.execSQL(table.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", name))
            }
            connection.execSQL("PRAGMA user_version = $version")
            connection.close()
            return file.readBytes()
        } finally {
            folder.deleteRecursively()
        }
    }
}
