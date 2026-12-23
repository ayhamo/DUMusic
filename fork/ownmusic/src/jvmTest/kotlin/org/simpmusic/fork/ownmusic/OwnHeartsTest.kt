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
package org.simpmusic.fork.ownmusic

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.sources.Problem
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OwnHeartsTest {
    private val folder = Files.createTempDirectory("own-hearts").toFile()
    private val file = folder.resolve("hearts.txt")

    @AfterTest
    fun clean() {
        folder.deleteRecursively()
    }

    @Test
    fun `a heart shows what the server says`(): Unit = runBlocking {
        val server = FakeServer()
        val hearts = OwnHearts(server.added(folder), file)
        assertEquals(false, hearts.of(server.song("1")))
        server.liked["1"] = true
        assertEquals(true, hearts.of(server.song("1")))
        server.problem = Problem.Unreachable
        assertNull(hearts.of(server.song("1")))
    }

    @Test
    fun `a heart given offline is sent after a restart`(): Unit = runBlocking {
        val server = FakeServer()
        val sources = server.added(folder)
        server.problem = Problem.Unreachable
        OwnHearts(sources, file).run {
            set(server.song("a b/ü"), true)
            assertEquals(1, flush())
            assertEquals(true, of(server.song("a b/ü")), "the wish shows although the server doesn't know it")
        }
        server.problem = null
        val afterRestart = OwnHearts(sources, file)
        assertEquals(true, afterRestart.of(server.song("a b/ü")))
        assertEquals(0, afterRestart.flush())
        assertEquals(mapOf("a b/ü" to true), server.liked.toMap())
        server.liked["a b/ü"] = false
        assertEquals(false, OwnHearts(sources, file).of(server.song("a b/ü")), "sent once, then the server decides again")
    }

    @Test
    fun `only the last wish counts`(): Unit = runBlocking {
        val server = FakeServer()
        val hearts = OwnHearts(server.added(folder), file)
        hearts.set(server.song("1"), true)
        hearts.set(server.song("1"), false)
        assertEquals(0, hearts.flush())
        assertEquals(mapOf("1" to false), server.liked.toMap())
    }

    @Test
    fun `an answer from before a new wish is thrown away`(): Unit = runBlocking {
        val server = FakeServer()
        val hearts = OwnHearts(server.added(folder), file)
        server.beforeAnswer = {
            hearts.set(server.song("1"), true)
            hearts.flush()
        }
        assertNull(hearts.of(server.song("1")))
    }

    @Test
    fun `what a server never takes doesn't wait for ever`(): Unit = runBlocking {
        val server = FakeServer()
        val sources = server.added(folder)
        val hearts = OwnHearts(sources, file)
        server.problem = Problem.NotFound
        hearts.set(server.song("gone"), true)
        assertEquals(0, hearts.flush())
        server.problem = Problem.Unreachable
        hearts.set(server.song("1"), true)
        assertEquals(1, hearts.flush())
        sources.remove(server.info.id)
        assertEquals(0, hearts.flush(), "the source was removed")

        val without = FakeServer(hearts = false)
        val local = OwnHearts(without.added(folder), file)
        local.set(without.song("1"), true)
        assertNull(OwnHearts(without.added(folder), folder.resolve("other")).of(without.song("1")))
        assertEquals(0, local.flush())
    }

    @Test
    fun `a heart that can't be written down is still known`(): Unit = runBlocking {
        val server = FakeServer()
        val sources = server.added(folder)
        // Nothing can be written into a folder that is a file.
        val hearts = OwnHearts(sources, folder.resolve("blocked").apply { writeText("") }.resolve("hearts.txt"))
        server.problem = Problem.Unreachable
        hearts.set(server.song("1"), true)
        assertEquals(true, hearts.of(server.song("1")))
        server.problem = null
        assertEquals(0, hearts.flush())
        assertEquals(true, server.liked["1"])
    }
}
