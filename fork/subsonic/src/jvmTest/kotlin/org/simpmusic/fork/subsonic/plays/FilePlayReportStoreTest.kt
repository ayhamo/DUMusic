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
