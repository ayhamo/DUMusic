/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import createDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class DamagedSettingsTest {
    @Test
    fun `a damaged file is kept beside the new one`() {
        val folder = Files.createTempDirectory("settings").toFile()
        try {
            val file = folder.resolve("settings.preferences_pb")
            val damaged = byteArrayOf(10, 100, 1, 2, 3)
            file.writeBytes(damaged)
            val key = stringPreferencesKey("a")
            val store = createDataStore { file.absolutePath }
            runBlocking {
                assertEquals(emptyMap(), store.data.first().asMap())
                store.edit { it[key] = "b" }
                assertEquals("b", store.data.first()[key])
            }
            assertContentEquals(damaged, folder.resolve("settings.preferences_pb.damaged").readBytes())
        } finally {
            folder.deleteRecursively()
        }
    }
}
