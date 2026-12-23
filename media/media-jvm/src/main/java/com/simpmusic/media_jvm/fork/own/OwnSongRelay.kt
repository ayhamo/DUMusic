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
package com.simpmusic.media_jvm.fork.own

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import org.simpmusic.fork.ownmusic.OwnCovers
import org.simpmusic.fork.ownmusic.OwnStreams
import org.simpmusic.fork.ownmusic.ownCoverOf
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.media.OpenedBytes
import java.io.IOException

/**
 * Hands the user's own songs and covers to mpv and the system's media panel, which can't send a server's
 * login or read a network share. They get an address on this PC with the item's id in it.
 */
internal class OwnSongRelay(
    private val streams: () -> OwnStreams,
    private val covers: () -> OwnCovers,
) {
    suspend fun answer(
        call: ApplicationCall,
        id: String,
    ) {
        val cover = ownCoverOf(id)
        try {
            if (cover != null) {
                val bytes = covers().run { load(locate(cover, COVER_PX)) }
                call.respond(ByteArrayAnswer(bytes))
            } else {
                song(call, id)
            }
        } catch (_: SourceException) {
            call.respond(HttpStatusCode.BadGateway)
        }
    }

    private suspend fun song(
        call: ApplicationCall,
        id: String,
    ) {
        val asked = call.request.headers[HttpHeaders.Range]?.let(RANGE::matchEntire)
        val from = asked?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val location = streams().locate(id)
        val opened = withContext(Dispatchers.IO) { streams().open(id, location, from) }
        try {
            val total = opened.length
            if (total != null && from > 0 && from >= total) {
                call.response.header(HttpHeaders.ContentRange, "bytes */$total")
                return call.respond(HttpStatusCode.RequestedRangeNotSatisfiable)
            }
            val last = asked?.groupValues?.get(2)?.toLongOrNull()
            val end = if (total == null) null else minOf(last ?: (total - 1), total - 1)
            val partly = asked != null && opened.seekable && total != null
            if (opened.seekable) call.response.header(HttpHeaders.AcceptRanges, "bytes")
            if (partly) call.response.header(HttpHeaders.ContentRange, "bytes $from-$end/$total")
            call.respond(SongAnswer(opened, if (partly) HttpStatusCode.PartialContent else HttpStatusCode.OK, end?.let { it - from + 1 }))
        } finally {
            opened.close()
        }
    }

    private class SongAnswer(
        private val opened: OpenedBytes,
        override val status: HttpStatusCode,
        override val contentLength: Long?,
    ) : OutgoingContent.WriteChannelContent() {
        override val contentType = opened.type?.let { runCatching { ContentType.parse(it) }.getOrNull() }

        override suspend fun writeTo(channel: ByteWriteChannel) {
            val buffer = ByteArray(64 * 1024)
            var left = contentLength ?: Long.MAX_VALUE
            while (left > 0) {
                val read = runInterruptible(Dispatchers.IO) { opened.input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt()) }
                if (read < 0) {
                    if (contentLength != null) throw IOException("The song ended early")
                    break
                }
                channel.writeFully(buffer, 0, read)
                left -= read
            }
        }
    }

    private class ByteArrayAnswer(
        private val bytes: ByteArray,
    ) : OutgoingContent.ByteArrayContent() {
        override val contentLength = bytes.size.toLong()

        override fun bytes() = bytes
    }

    companion object {
        private const val COVER_PX = 640
        private val RANGE = Regex("bytes=(\\d+)-(\\d*)")

        /** With what the app has. Nothing is made before mpv asks for an own song. */
        val app =
            OwnSongRelay(
                streams = { GlobalContext.get().get() },
                covers = { GlobalContext.get().get() },
            )
    }
}
