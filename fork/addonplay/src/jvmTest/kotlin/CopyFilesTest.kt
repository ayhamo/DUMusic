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
package org.simpmusic.fork.addonplay

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.After
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.simpmusic.fork.addonplay.files.CopyFile
import org.simpmusic.fork.addonplay.files.CopyFiles
import org.simpmusic.fork.addonplay.files.CopyLink
import org.simpmusic.fork.addonplay.save.CopyFetch
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.AudioFormat
import org.simpmusic.fork.addons.Transport
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CopyFilesTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sound = ByteArray(1000) { it.toByte() }
    private val link = CopyLink(
        {
            AddonCopy(
                "1", "One", "one.example", "a", "https://cdn.example/a", emptyMap(), "UA", Transport.FILE,
                AudioFormat("flac"), null, 120.0, null, cached = false, verified = true, why = "",
            )
        },
        { false },
    )

    @After
    fun close() = scope.cancel()

    private fun client(answer: (Interceptor.Chain) -> Response) = OkHttpClient.Builder().addInterceptor(Interceptor(answer)).build()

    private fun answer(request: Request, code: Int, body: ResponseBody, range: String? = null) =
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("").body(body)
            .apply { if (range != null) header("Content-Range", range) }.build()

    private fun kept(): Set<String> =
        File(System.getProperty("java.io.tmpdir")).list().orEmpty().filter { it.startsWith(CopyFile.NAME) }.toSet()

    @Test
    fun `no copy is left on the disk, neither an old one nor our own`() = runBlocking<Unit> {
        val old = File.createTempFile(CopyFile.NAME, null)
        val files = CopyFiles(client { answer(it.request(), 206, sound.toResponseBody(), "bytes 0-999/1000") }, 2)
        assertFalse(old.exists())
        // Those of a running app, on Windows.
        val others = kept()

        val file = assertNotNull(files.of(link, 0))
        val read = ByteArray(10)
        assertEquals(10, file.read(0, read, 10))
        assertContentEquals(sound.copyOf(10), read)
        assertEquals(1, (kept() - others).size)
        files.close()
        assertEquals(others, kept())
        assertFailsWith<IOException> { file.read(0, read, 10) }
    }

    @Test
    fun `a size that is no number is no size`() = runBlocking<Unit> {
        val most = "9".repeat(30)
        CopyFiles(client { answer(it.request(), 206, sound.toResponseBody(), "bytes 0-999/$most") }, 2).use { assertNull(it.of(link, 0)) }
        CopyFiles(client { answer(it.request(), 206, sound.toResponseBody(), "bytes $most-$most/1000") }, 2).use { assertNull(it.of(link, 0)) }
    }

    @Test
    fun `a request nobody waits for any more is ended`() = runBlocking<Unit> {
        val asked = CountDownLatch(1)
        val ended = CountDownLatch(1)
        val http = client { chain ->
            asked.countDown()
            untilEnded(chain.call())
            ended.countDown()
            throw IOException("Canceled")
        }
        CopyFiles(http, 2).use { files ->
            val waiting = scope.async { files.of(link, 0) }
            assertTrue(asked.await(5, TimeUnit.SECONDS))
            waiting.cancel()
            assertTrue(ended.await(5, TimeUnit.SECONDS))
            assertFailsWith<CancellationException> { waiting.await() }
        }
    }

    @Test
    fun `stopping a download doesn't wait for its server`() = runBlocking<Unit> {
        val reading = CountDownLatch(1)
        val http = client { chain ->
            val stalled = object : Source {
                override fun read(sink: Buffer, byteCount: Long): Long {
                    reading.countDown()
                    untilEnded(chain.call())
                    throw IOException("Canceled")
                }

                override fun timeout() = Timeout.NONE

                override fun close() = Unit
            }
            answer(chain.request(), 200, stalled.buffer().asResponseBody(null, 1000))
        }
        val loading = scope.async { CopyFetch(http).load(link.copy(), folder.newFile()) {} }
        assertTrue(reading.await(5, TimeUnit.SECONDS))
        loading.cancel()
        withTimeout(5000) { loading.join() }
        // The connection it broke off is no failure of the network.
        assertFailsWith<CancellationException> { loading.await() }
    }

    /** As a server that says nothing. Gives up after a while, so that a failing test ends too. */
    private fun untilEnded(call: Call) {
        val end = System.nanoTime() + 20_000_000_000
        while (!call.isCanceled() && System.nanoTime() < end) Thread.sleep(5)
    }
}
