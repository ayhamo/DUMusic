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

import com.maxrave.ktorext.network.OwnSongGuard
import com.maxrave.ktorext.network.OwnSongLeakException
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.Protocol
import java.net.URLEncoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OwnSongGuardTest {
    private var sent = 0

    /** Answers in place of the network, so nothing leaves this test. */
    private val answer = Interceptor { chain ->
        sent++
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body("".toResponseBody()).build()
    }
    private val http = OkHttpClient.Builder().addInterceptor(OwnSongGuard).addInterceptor(answer).build()

    private fun send(url: String, body: String? = null) =
        http.newCall(Request.Builder().url(url).apply { body?.let { post(it.toRequestBody()) } }.build()).execute().close()

    @Test
    fun aRequestThatNamesAnOwnSongIsNotSent() {
        assertFailsWith<OwnSongLeakException> { send("https://music.youtube.com/watch?v=$SONG") }
        assertFailsWith<OwnSongLeakException> { send("https://music.youtube.com/watch?v=" + URLEncoder.encode(SONG, "UTF-8")) }
        assertFailsWith<OwnSongLeakException> { send("https://music.youtube.com/youtubei/v1/next", """{"videoId":"$SONG"}""") }
        assertEquals(0, sent)
    }

    @Test
    fun everythingElseIs() {
        send("https://music.youtube.com/youtubei/v1/next", """{"videoId":"dQw4w9WgXcQ","title":"My own: song"}""")
        send("http://127.0.0.1:4000/own?id=$SONG")
        assertEquals(2, sent)
    }

    private companion object {
        const val SONG = "own:song:navidrome-1:abc"
    }
}
