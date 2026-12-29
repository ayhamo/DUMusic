/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.media

import okhttp3.OkHttpClient
import org.simpmusic.fork.sources.MockServer
import org.simpmusic.fork.sources.MockServer.Reply
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.assertProblem
import org.simpmusic.fork.sources.inTemporaryFolder
import org.simpmusic.fork.sources.put
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocationOpenerTest {
    private val opener = LocationOpener(OkHttpClient())
    private val song = "ID3".encodeToByteArray() + ByteArray(2_000) { (it % 7).toByte() }

    private fun withAnswer(body: ByteArray, type: String?, test: (MediaLocation) -> Unit) =
        MockServer { Reply(200, body, if (type == null) emptyMap() else mapOf("Content-Type" to type)) }
            .use { test(MediaLocation.Http(it.url + "/song", emptyMap(), "k")) }

    @Test
    fun `a message is no song`() {
        val messages = listOf(
            "{\"subsonic-response\":{\"status\":\"failed\"}}" to "application/json",
            "<html>Sign in</html>" to "text/html",
            " \n<?xml version=\"1.0\"?>" to null,
            "Not found" to "text/plain",
        )
        for ((text, type) in messages) {
            withAnswer(text.encodeToByteArray(), type) { location ->
                assertProblem(Problem.Server) { opener.open(location).close() }
                assertProblem(Problem.Server) { opener.open(location, position = 5).close() }
            }
        }
    }

    @Test
    fun `a song plays whatever the server calls it`() {
        for (type in listOf("application/octet-stream", "text/plain", "audio/mpeg", null)) {
            withAnswer(song, type) { location ->
                assertContentEquals(song, opener.open(location).use { it.input.readBytes() }, "$type")
                assertContentEquals(song.drop(10).toByteArray(), opener.open(location, position = 10).use { it.input.readBytes() }, "$type")
            }
        }
    }

    @Test
    fun `small reads don't each ask the network share`() {
        val file = ByteArray(300_000) { (it * 7).toByte() }
        var asked = 0
        val share = object : RangeReader {
            private val real = MemoryReader(file)
            override val length get() = real.length

            override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
                asked++
                return real.read(position, buffer, offset, count)
            }
        }
        val got = ByteArrayOutputStream()
        opener.open(MediaLocation.Reader("k") { share }, position = 10).use {
            val frame = ByteArray(1_000)
            while (true) {
                val read = it.input.read(frame)
                if (read < 0) break
                got.write(frame, 0, read)
            }
        }
        assertContentEquals(file.copyOfRange(10, file.size), got.toByteArray())
        assertTrue(asked <= 6, "$asked") // five parts of 64 KB, and the end
    }

    @Test
    fun `what was stored wrongly is known by its start`() = inTemporaryFolder { folder ->
        assertTrue(folder.put("page", "<html>".encodeToByteArray()).holdsMessage())
        assertFalse(folder.put("song", song).holdsMessage())
        assertFalse(folder.put("empty").holdsMessage())
    }
}
