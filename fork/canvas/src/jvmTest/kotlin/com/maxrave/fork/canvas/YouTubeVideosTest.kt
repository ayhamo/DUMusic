/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class YouTubeVideosTest {
    private var visitors = 0

    /** Every link carries the visitor it was made for; only those of [good] can be read. */
    private fun youTube(good: Int) =
        YouTubeVideos(
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    val visitor = request.header("X-Goog-Visitor-Id")
                    val (code, body) =
                        when {
                            request.url.encodedPath.endsWith("visitor_id") -> 200 to """{"responseContext":{"visitorData":"${++visitors}"}}"""
                            request.url.encodedPath.endsWith("player") -> 200 to player("https://video.test/$visitor?a=1")
                            request.url.encodedPath == "/$good" -> 200 to "head"
                            else -> 403 to ""
                        }
                    Response
                        .Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("")
                        .body(body.toResponseBody())
                        .build()
                }.build(),
        )

    private fun player(url: String) =
        """{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[{"url":"$url","height":720,"fps":30,
        "mimeType":"video/mp4; codecs=\"avc1.4d401f\"","initRange":{"start":"0","end":"1"},"indexRange":{"start":"2","end":"3"}}]}}"""

    @Test
    fun `a visitor whose links are refused is replaced and the next one kept`() {
        val youTube = youTube(good = 3)
        var left = 3
        assertContentEquals("head".toByteArray(), youTube.open("a", 720) { left-- > 0 }.head)
        youTube.open("b", 720) { false }
        assertEquals(3, visitors)
    }

    @Test
    fun `it stops asking when no more visitors are allowed`() {
        var left = 3
        assertFailsWith<HttpFailure> { youTube(good = 9).open("a", 720) { left-- > 0 } }
        assertEquals(4, visitors)
    }
}
