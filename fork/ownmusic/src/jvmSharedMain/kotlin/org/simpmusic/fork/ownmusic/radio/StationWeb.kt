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
package org.simpmusic.fork.ownmusic.radio

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/** Opens the addresses of stations. They belong to strangers, so they get nothing but the request itself. */
internal class StationWeb(client: OkHttpClient) {
    /** [titles] is how many bytes of sound lie between two titles, or null. */
    class Opened(val input: InputStream, val type: String?, val titles: Int?)

    private val http = client.newBuilder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()

    /** The sound behind [address], through at most a few playlists on the way. */
    fun open(address: String): Opened {
        var at = address
        repeat(MAX_STEPS) {
            val response = send(at)
            val type = response.header("Content-Type")
            val here = response.request.url.toString()
            if (!RadioPlaylist.isPlaylist(type, here)) {
                return Opened(response.body.byteStream(), type, response.header("icy-metaint")?.trim()?.toIntOrNull()?.takeIf { it > 0 })
            }
            val text = text(response)
            if (RadioPlaylist.isHls(text)) return Opened(HlsInput(this, here), null, null)
            at = RadioPlaylist.firstStream(text, here) ?: throw nothing()
        }
        throw nothing()
    }

    /** A small text file and the address it really came from. */
    fun text(address: String): Pair<String, String> = send(address).let { text(it) to it.request.url.toString() }

    fun bytes(address: String): InputStream = send(address).body.byteStream()

    private fun send(address: String): Response {
        val request = try {
            Request.Builder().url(address).header("Icy-MetaData", "1").header("Accept-Encoding", "identity").build()
        } catch (_: IllegalArgumentException) {
            throw SourceException(Problem.Address, "The station's address isn't a web address")
        }
        val response = try {
            http.newCall(request).execute()
        } catch (e: IOException) {
            throw SourceException(Problem.Unreachable, "The station doesn't answer", e.javaClass.simpleName)
        }
        if (!response.isSuccessful) response.use { throw SourceException(Problem.Server, "The station isn't on air (HTTP ${it.code})") }
        return response
    }

    private fun text(response: Response): String = response.use {
        val source = it.body.source()
        source.request(MAX_TEXT)
        source.readUtf8(minOf(source.buffer.size, MAX_TEXT))
    }

    private fun nothing() = SourceException(Problem.Server, "The station's address leads to nothing that plays")

    private companion object {
        const val MAX_STEPS = 4
        const val MAX_TEXT = 256L * 1024
    }
}
