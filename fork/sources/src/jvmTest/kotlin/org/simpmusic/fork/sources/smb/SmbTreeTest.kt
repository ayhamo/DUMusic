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
package org.simpmusic.fork.sources.smb

import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.assertProblem
import org.simpmusic.fork.sources.bytes
import org.simpmusic.fork.sources.media.MemoryReader
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class SmbTreeTest {
    private val content = ByteArray(200_000) { it.toByte() }

    /** A share whose connections can be cut. */
    private inner class FakeServer {
        var connections = 0
        var refuses: SourceException? = null
        var isOff = false
        private var generation = 0

        fun cut() {
            generation++
        }

        fun connect(): SmbShare {
            connections++
            if (isOff) throw IOException("smb://me:pw@nas is off")
            refuses?.let { throw it }
            val mine = generation
            fun check() {
                if (mine != generation) throw IOException("closed")
            }
            return object : SmbShare {
                override fun list(path: String): List<SmbFile> {
                    check()
                    if (path != "Music") throw SourceException(Problem.NotFound, "no $path")
                    return listOf(SmbFile(".", true, 0, 0), SmbFile("..", true, 0, 0), SmbFile("Rock", true, 0, 1), SmbFile("a.mp3", false, 5, 2))
                }

                override fun open(path: String): SmbHandle {
                    check()
                    val file = MemoryReader(content)
                    return object : SmbHandle {
                        override val length = file.length

                        override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
                            check()
                            return file.read(position, buffer, offset, minOf(count, 60_000))
                        }

                        override fun close() = check()
                    }
                }

                override fun close() {}
            }
        }
    }

    private val server = FakeServer()
    private val tree = SmbTree("Music", server::connect)

    @Test
    fun `lists its folder`() {
        assertEquals(listOf("Rock" to null, "a.mp3" to 5L), tree.list("").map { it.path to it.size })
        assertProblem(Problem.NotFound) { tree.list("Rock") }
        assertEquals(1, server.connections)
    }

    @Test
    fun `a dropped connection isn't noticed`() {
        tree.list("")
        server.cut()
        tree.list("")
        val reader = tree.open("a.mp3")
        server.cut()
        assertContentEquals(content, reader.bytes())
        assertEquals(3, server.connections)
    }

    @Test
    fun `a refused login is never tried twice`() {
        server.refuses = SourceException(Problem.Login, "no")
        assertProblem(Problem.Login) { tree.list("") }
        assertEquals(1, server.connections)
    }

    @Test
    fun `a server that is off is said without its address`() {
        server.isOff = true
        val failure = assertProblem(Problem.Unreachable) { tree.open("a.mp3") }
        assertFalse("pw" in "$failure ${failure.detail}")
    }

    @Test
    fun `what the server's statuses mean`() {
        assertNull(SmbjShare.refusal("STATUS_NETWORK_NAME_DELETED"))
        assertEquals(Problem.Login, SmbjShare.refusal("STATUS_LOGON_FAILURE")?.problem)
        assertEquals(Problem.Login, SmbjShare.refusal("STATUS_ACCOUNT_LOCKED_OUT")?.problem)
        assertEquals(Problem.NotAllowed, SmbjShare.refusal("STATUS_ACCESS_DENIED")?.problem)
        assertEquals(Problem.NotFound, SmbjShare.refusal("STATUS_OBJECT_PATH_NOT_FOUND")?.problem)
        assertEquals(Problem.NotFound, SmbjShare.refusal("STATUS_BAD_NETWORK_NAME")?.problem)
        assertEquals(Problem.Server, SmbjShare.refusal("STATUS_DISK_FULL")?.problem)
    }
}
