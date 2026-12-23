/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.plays

import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class FilePlayReportStoreTest {
    private val folder = Files.createTempDirectory("plays").toFile()
    private val file = folder.resolve("new/plays.json")

    @AfterTest
    fun clean() {
        folder.deleteRecursively()
    }

    @Test
    fun `plays survive a restart`() = runBlocking {
        val plays = listOf(PlayReport("ayla@http://nas", "s1", 1, tried = true), PlayReport("ayla@http://nas", "s2", 2, refusals = 3))
        assertEquals(emptyList(), FilePlayReportStore(file).load())
        FilePlayReportStore(file).save(plays)
        assertEquals(plays, FilePlayReportStore(file).load())
        assertEquals(listOf("plays.json"), file.parentFile.list()?.toList())
    }

    @Test
    fun `a damaged file starts over`() = runBlocking {
        file.parentFile.mkdirs()
        file.writeText("[{\"account\":")
        assertEquals(emptyList(), FilePlayReportStore(file).load())
    }
}
