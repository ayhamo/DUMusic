/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SearchPauseTest {
    private var nowMs = 0L
    private var sent = 0
    private val pause = SearchPause { nowMs }

    private fun refuse(code: Int = 429): () -> String =
        {
            sent++
            throw HttpFailure(code)
        }

    private fun answer(): () -> String =
        {
            sent++
            "ok"
        }

    @Test
    fun `each refusal doubles the pause up to 16 minutes`() {
        for (minutes in listOf(2, 4, 8, 16, 16)) {
            assertFailsWith<HttpFailure> { pause.byItself(refuse()) }
            val before = sent
            nowMs += minutes * 60_000L - 1
            assertFailsWith<IOException> { pause.byItself(answer()) }
            assertEquals(before, sent)
            nowMs += 1
        }
    }

    @Test
    fun `a good answer brings back the short pause`() {
        repeat(3) {
            assertFailsWith<HttpFailure> { pause.byItself(refuse(403)) }
            nowMs += 16 * 60_000L
        }
        assertEquals("ok", pause.byItself(answer()))
        assertFailsWith<HttpFailure> { pause.byItself(refuse()) }
        nowMs += 2 * 60_000L
        assertEquals("ok", pause.byItself(answer()))
    }

    @Test
    fun `a person's search is always sent, doesn't lengthen a pause and ends it when it is answered`() {
        assertFailsWith<HttpFailure> { pause.byItself(refuse()) }
        repeat(5) { assertFailsWith<HttpFailure> { pause.byPerson(refuse()) } }
        assertEquals(6, sent)
        nowMs += 2 * 60_000L
        assertFailsWith<HttpFailure> { pause.byItself(refuse()) }
        assertEquals("ok", pause.byPerson(answer()))
        assertEquals("ok", pause.byItself(answer()))
    }

    @Test
    fun `other failures pause nothing`() {
        assertFailsWith<HttpFailure> { pause.byItself(refuse(500)) }
        assertFailsWith<IOException> { pause.byItself<String> { throw IOException("offline") } }
        assertEquals("ok", pause.byItself(answer()))
    }

    @Test
    fun `the next song sends no search after a refusal, but the listener's own goes out`() {
        var code = 429
        val searches = ArrayList<String>()
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    searches += chain.request().url.encodedPath
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("")
                        .body("{}".toResponseBody())
                        .build()
                }.build()
        val folder = createTempDirectory("loops").toFile()
        try {
            val maker =
                LoopMaker(
                    folder,
                    client,
                    object : PictureReader {
                        override fun picture(bytes: ByteArray) = null

                        override fun frames(file: File): List<IntArray> = emptyList()
                    },
                )

            fun song(id: String) = LoopSong(id, "Title $id", "Somebody", 200_000)
            runBlocking {
                assertFailsWith<HttpFailure> { maker.find(song("a"), SongChoice()) }
                assertEquals(1, searches.size)
                assertFailsWith<IOException> { maker.find(song("b"), SongChoice()) }
                assertEquals(1, searches.size)
                code = 200
                assertEquals(emptyList(), maker.videos(song("b"), emptySet()))
                assertEquals(2, searches.size)
                assertNull(maker.find(song("b"), SongChoice()))
                assertEquals(4, searches.size)
            }
        } finally {
            folder.deleteRecursively()
        }
    }
}
