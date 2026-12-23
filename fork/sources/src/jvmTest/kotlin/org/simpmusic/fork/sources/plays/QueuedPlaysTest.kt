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
package org.simpmusic.fork.sources.plays

import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.device.LocalTree
import org.simpmusic.fork.sources.files.FileSource
import org.simpmusic.fork.sources.inTemporaryFolder
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class QueuedPlaysTest {
    private val song = SourceKey("x", ItemKind.Song, "1")

    @Test
    fun `plays wait for the network and aren't counted twice`() = inTemporaryFolder { folder ->
        val source = FileSource(SourceInfo("x", SourceKind.Emby, "x"), LocalTree(emptyList()), File(folder, "i"))
        var failure: SourceException? = SourceException(Problem.Unreachable, "off")
        var last: Long? = null
        val sent = mutableListOf<Long>()
        val target = PlayTarget("x", { _, at -> failure?.let { throw it }; sent += at }, { last })
        fun plays() = QueuedPlays(source, File(folder, "plays"), target)

        plays().run {
            played(song, 10_000)
            played(song, 20_000)
            assertEquals(2, flush())
        }
        // The first did arrive, only its answer was lost.
        failure = null
        last = 10_000
        assertEquals(0, plays().flush())
        assertEquals(listOf(20_000L), sent)
    }

    @Test
    fun `a song that is gone doesn't hold up the others`() = inTemporaryFolder { folder ->
        val source = FileSource(SourceInfo("x", SourceKind.Emby, "x"), LocalTree(emptyList()), File(folder, "i"))
        val target = PlayTarget("x", { _, _ -> throw SourceException(Problem.NotFound, "gone") }, { null })
        val plays = QueuedPlays(source, File(folder, "plays"), target)
        plays.played(song, 10_000)
        assertEquals(0, plays.flush())
    }

    @Test
    fun `a play waits as long as it isn't the server that refuses it`() = inTemporaryFolder { folder ->
        val source = FileSource(SourceInfo("x", SourceKind.Emby, "x"), LocalTree(emptyList()), File(folder, "i"))
        var failure = SourceException(Problem.Server, "stopped", status = 502)
        val plays = QueuedPlays(source, File(folder, "plays"), PlayTarget("x", { _, _ -> throw failure }, { null }))
        plays.played(song, 10_000)
        for (passing in listOf(failure, SourceException(Problem.Server, "a sign-in page"), SourceException(Problem.Address, "moved"), SourceException(Problem.Login, "expired"))) {
            failure = passing
            repeat(6) { assertEquals(1, plays.flush(), passing.message) }
        }
        failure = SourceException(Problem.Server, "bad request", status = 400)
        repeat(5) { plays.flush() }
        assertEquals(0, plays.flush())
    }

    @Test
    fun `a 404 of a server that is off is no missing song`() = inTemporaryFolder { folder ->
        val off = FileSource(SourceInfo("x", SourceKind.Emby, "x"), LocalTree(listOf(File(folder, "gone").path)), File(folder, "i"))
        val plays = QueuedPlays(off, File(folder, "plays"), PlayTarget("x", { _, _ -> throw SourceException(Problem.NotFound, "404") }, { null }))
        plays.played(song, 10_000)
        assertEquals(1, plays.flush())
    }
}
