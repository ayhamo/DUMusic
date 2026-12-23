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
package org.simpmusic.fork.sources.media

import okhttp3.OkHttpClient
import org.simpmusic.fork.sources.MockServer
import org.simpmusic.fork.sources.MockServer.Reply
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.assertProblem
import org.simpmusic.fork.sources.inTemporaryFolder
import org.simpmusic.fork.sources.put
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
    fun `what was stored wrongly is known by its start`() = inTemporaryFolder { folder ->
        assertTrue(folder.put("page", "<html>".encodeToByteArray()).holdsMessage())
        assertFalse(folder.put("song", song).holdsMessage())
        assertFalse(folder.put("empty").holdsMessage())
    }
}
