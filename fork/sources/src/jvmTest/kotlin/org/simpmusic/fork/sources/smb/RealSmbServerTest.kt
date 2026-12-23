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

import org.junit.Assume.assumeNotNull
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.assertProblem
import org.simpmusic.fork.sources.audio
import org.simpmusic.fork.sources.bytes
import org.simpmusic.fork.sources.files.FileSource
import org.simpmusic.fork.sources.inTemporaryFolder
import org.simpmusic.fork.sources.media.readFully
import org.simpmusic.fork.sources.readerBytes
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/**
 * Against a real server, and skipped without one. `SMB_TEST_SERVER` is its address; it has a share
 * `music` for `tester` with the password `test-only`, and the same as `open` for guests. Both hold
 * `Ä b/full.flac` from this module's test files and `big.bin`, 3 MB of the bytes 0 to 250 over and over.
 */
class RealSmbServerTest {
    private val server: String? = System.getenv("SMB_TEST_SERVER")

    @BeforeTest
    fun skipWithoutServer() = assumeNotNull(server)

    private fun tree(share: String, username: String = "tester", password: String = "test-only"): SmbTree {
        val address = SmbAddress.parse("smb://$server/$share")
        return SmbTree(address.folder) { SmbjShare.connect(address, username, password) }
    }

    @Test
    fun `a library is found and read`() = inTemporaryFolder { folder ->
        for (tree in listOf(tree("music"), tree("open", username = "", password = ""))) {
            FileSource(SourceInfo("s", SourceKind.Smb, "NAS"), tree, File(folder, "index")).use { source ->
                source.scan.run()
                val song = source.songs().items.single()
                assertEquals("Größe – 大" to "Ä b/full.flac", song.title to song.key.item)
                assertContentEquals(audio("full.flac"), source.stream(song.key).readerBytes())
            }
            File(folder, "index").delete()
        }
    }

    @Test
    fun `a folder of the share and any part of a large file`() {
        assertEquals(listOf("full.flac"), tree("music/Ä b").use { tree -> tree.list("").map { it.path } })
        tree("music").use { tree ->
            tree.open("big.bin").use { file ->
                assertEquals(3_000_000, file.length)
                val part = ByteArray(1_500_000)
                assertEquals(part.size, file.readFully(1_234_567, part, 0, part.size))
                assertContentEquals(ByteArray(part.size) { ((1_234_567 + it) % 251).toByte() }, part)
                assertEquals(-1, file.read(3_000_000, part, 0, 10))
            }
            assertEquals(3_000_000, tree.open("big.bin").bytes().size)
        }
    }

    @Test
    fun `a cut connection isn't noticed`() {
        val real = SmbAddress.parse("smb://$server/music")
        CuttableProxy(real.host, real.port).use { proxy ->
            val address = real.copy(host = "127.0.0.1", port = proxy.port)
            SmbTree("") { SmbjShare.connect(address, "tester", "test-only") }.use { tree ->
                val file = tree.open("big.bin")
                val part = ByteArray(1_000)
                assertEquals(1_000, file.readFully(0, part, 0, 1_000))
                proxy.cut()
                assertEquals(1_000, file.readFully(2_000_000, part, 0, 1_000))
                assertEquals((2_000_000 % 251).toByte(), part[0])
                proxy.cut()
                assertEquals(2, tree.list("").size)
                assertEquals(3, proxy.connections)
            }
        }
    }

    /** Passes everything on, until it is told to drop it. */
    private class CuttableProxy(host: String, realPort: Int) : Closeable {
        private val listening = ServerSocket(0)
        private val sockets = CopyOnWriteArrayList<Socket>()
        var connections = 0
        val port: Int get() = listening.localPort

        init {
            thread(isDaemon = true) {
                while (!listening.isClosed) {
                    val here = try {
                        listening.accept()
                    } catch (_: IOException) {
                        break
                    }
                    connections++
                    val there = Socket(host, realPort)
                    sockets += listOf(here, there)
                    pass(here, there)
                    pass(there, here)
                }
            }
        }

        private fun pass(from: Socket, to: Socket) = thread(isDaemon = true) {
            try {
                from.getInputStream().copyTo(to.getOutputStream())
            } catch (_: IOException) {
                // Cut.
            }
        }

        fun cut() {
            sockets.forEach { it.close() }
            sockets.clear()
        }

        override fun close() {
            listening.close()
            cut()
        }
    }

    @Test
    fun `what a real server says no with`() {
        assertProblem(Problem.Login) { tree("music", password = "wrong").list("") }
        assertProblem(Problem.NotFound) { tree("nothing").list("") }
        tree("music").use { tree ->
            assertProblem(Problem.NotFound) { tree.list("nothing") }
            assertProblem(Problem.NotFound) { tree.open("nothing.mp3") }
        }
    }
}
