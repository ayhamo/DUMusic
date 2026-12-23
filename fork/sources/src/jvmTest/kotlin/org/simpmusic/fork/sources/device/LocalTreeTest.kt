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
package org.simpmusic.fork.sources.device

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.assertProblem
import org.simpmusic.fork.sources.files.walk
import org.simpmusic.fork.sources.inTemporaryFolder
import org.simpmusic.fork.sources.put
import java.io.File
import java.io.IOException
import java.net.URI
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LocalTreeTest {
    @Test
    fun `a folder inside another is only searched once`() = inTemporaryFolder { folder ->
        val tree = LocalTree(listOf(File(folder, "a/b").path, File(folder, "a").path, File(folder, "ab").path))
        assertEquals(listOf("a", "ab"), tree.roots.map { it.substringAfterLast('/') })
    }

    @Test
    fun `a link back to the folder around it has an end`() = inTemporaryFolder { folder ->
        folder.put("music/x/a.mp3")
        // Windows only lets administrators make links; there this checks the rest.
        runCatching { Files.createSymbolicLink(File(folder, "music/x/loop").toPath(), File(folder, "music").toPath()) }
        assertEquals(1, walk(LocalTree(listOf(File(folder, "music").path)), 2).files.size)
    }

    @Test
    fun `changes are noticed, also in a new folder`() = inTemporaryFolder { folder ->
        val changes = folderChanges(listOf(folder.path), settleMs = 100)
        for (path in listOf("new/a.mp3", "new/deeper/b.mp3")) {
            coroutineScope {
                val change = async(Dispatchers.IO) { withTimeout(20_000) { changes.first() } }
                delay(500)
                folder.put(path)
                change.await()
            }
        }
    }

    @Test
    fun `many changes are one`() = inTemporaryFolder { folder ->
        var seen = 0
        coroutineScope {
            val watching = async(Dispatchers.IO) { folderChanges(listOf(folder.path), settleMs = 700).collect { seen++ } }
            delay(500)
            repeat(20) {
                folder.put("$it.mp3")
                delay(20)
            }
            delay(2_500)
            watching.cancel()
        }
        assertEquals(1, seen)
    }

    @Test
    fun `a drive pulled out in the middle of a folder is a problem like others`() {
        assertProblem(Problem.Server) { readingFiles<Unit> { throw DirectoryIteratorException(IOException("gone")) } }
    }

    /** The shares of Windows (`\\nas\music`) can only be tried there; here the way there and back is. */
    @Test
    fun `an address leads back to its file and names no server`() = inTemporaryFolder { folder ->
        val file = folder.put("Ä b#c/100%.mp3")
        val uri = URI(LocalTree(listOf(folder.path)).location(file.path, "k").uri)
        assertNull(uri.rawAuthority)
        assertEquals(file, File(uri))
    }
}
