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
package com.simpmusic.media_jvm.fork.addons

import com.maxrave.logger.Logger
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.server.application.ApplicationCall
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Response
import org.simpmusic.fork.addonplay.play.ReadyCopy
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.Transport
import org.simpmusic.fork.addons.parts.CopyParts
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.security.SecureRandom
import java.util.Locale
import kotlin.math.ceil

/**
 * mpv opens an addon's copy through this server, which listens on this computer only and behind a random path: so the
 * copy's own headers and the rules for redirects hold for every request, its real address, which may hold a key, never
 * reaches mpv, and a link that ran out is replaced without mpv noticing. A copy in pieces (HLS or DASH) is given to mpv
 * as a plain playlist of them.
 */
internal class CopyRelay(client: OkHttpClient, private val renew: suspend (ReadyCopy) -> Boolean) {
    /** A server that stalls is asked again, see [goOn]: waiting longer rarely helped. */
    private val http = client.newBuilder().readTimeout(STALL_SEC, TimeUnit.SECONDS).build()

    /** One copy as mpv knows it. */
    private class Entry(val copy: () -> AddonCopy, val renew: suspend () -> Boolean) {
        /** Of [partsOf]; read again when the link was renewed. */
        var parts: CopyParts? = null
        var partsOf: AddonCopy? = null
    }

    private val token = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    /** Enough for the songs loaded at any time; older ones have been played. */
    private val entries =
        object : LinkedHashMap<Int, Entry>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<Int, Entry>) = size > KEPT
        }
    private var count = 0

    private val port: Int by lazy(::start)

    /** What mpv opens for [ready]. */
    fun link(ready: ReadyCopy): String = add(ready.copy, Entry({ ready.copy }, { renew(ready) }))

    /** For the comparison, before a copy is anyone's. */
    fun link(copy: AddonCopy): String = add(copy, Entry({ copy }, { false }))

    private fun add(
        copy: AddonCopy,
        entry: Entry,
    ): String {
        val id = synchronized(entries) { (++count).also { entries[it] = entry } }
        return "http://127.0.0.1:$port/$token/$id/" + if (copy.transport == Transport.FILE) "file" else "list.m3u8"
    }

    private fun start(): Int {
        val free =
            ServerSocket().use {
                it.bind(InetSocketAddress("127.0.0.1", 0))
                it.localPort
            }
        embeddedServer(CIO, port = free, host = "127.0.0.1") {
            routing {
                get("/{token}/{id}/{name}") { answer(call) }
            }
        }.start(wait = false)
        return free
    }

    private suspend fun answer(call: ApplicationCall) {
        val entry = call.parameters["id"]?.toIntOrNull()?.let { synchronized(entries) { entries[it] } }
        if (call.parameters["token"] != token || entry == null) return call.respond(HttpStatusCode.NotFound)
        val name = call.parameters["name"].orEmpty()
        try {
            if (name == "list.m3u8") {
                call.respondText(playlist(partsOf(entry)), ContentType("application", "vnd.apple.mpegurl"))
            } else {
                val part = name.substringBefore('.').toIntOrNull()
                pass(call, entry, part, open(entry, part, call.request.headers[HttpHeaders.Range]))
            }
        } catch (e: IOException) {
            // The player left, as it does at every seek, or it asks for the rest again.
            if (call.response.isCommitted) return
            // The class alone: the message can hold the address.
            Logger.w(TAG, "a copy couldn't be read: ${e.javaClass.simpleName}")
            call.respond(HttpStatusCode.BadGateway)
        }
    }

    /** @param part of a copy in pieces; null for a whole file. */
    private suspend fun open(
        entry: Entry,
        part: Int?,
        range: String?,
    ): Response {
        val first =
            try {
                ask(entry, part, range)
            } catch (_: SocketTimeoutException) {
                ask(entry, part, range)
            }
        if (first.code !in EXPIRED) return first
        first.close()
        if (entry.renew()) Logger.i(TAG, "a link had run out and was replaced")
        return ask(entry, part, range)
    }

    private suspend fun ask(
        entry: Entry,
        part: Int?,
        range: String?,
    ): Response {
        val copy = entry.copy()
        val piece = part?.let { partsOf(entry).parts.getOrNull(it) ?: throw IOException("no such part") }
        val request = CopyParts.request(copy, piece?.url ?: copy.url, piece?.offset ?: 0, piece?.length)
        // A part that is itself a range of a file is always read whole.
        if (range != null && piece?.isWhole != false) request.header("Range", range)
        return withContext(Dispatchers.IO) { http.newCall(request.build()).execute() }
    }

    private suspend fun partsOf(entry: Entry): CopyParts {
        val copy = entry.copy()
        entry.parts?.takeIf { entry.partsOf === copy }?.let { return it }
        return withContext(Dispatchers.IO) { CopyParts.of(copy, http) }.also {
            entry.parts = it
            entry.partsOf = copy
        }
    }

    private fun playlist(all: CopyParts): String =
        buildString {
            // FFmpeg believes a part's ending, so it gets the true kind and never the server's own name.
            val ending = if (all.hasInit || all.parts.size == 1) "mp4" else "ts"
            append("#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-PLAYLIST-TYPE:VOD\n")
            append("#EXT-X-TARGETDURATION:${ceil(all.parts.maxOf { it.seconds }).toInt().coerceAtLeast(1)}\n")
            all.parts.forEachIndexed { i, part ->
                if (i == 0 && all.hasInit) {
                    append("#EXT-X-MAP:URI=\"0.$ending\"\n")
                } else {
                    // A manifest that is one plain file says no length here; mpv finds the real one inside.
                    val seconds = part.seconds.takeIf { it > 0 } ?: UNKNOWN_SEC
                    append("#EXTINF:${"%.6f".format(Locale.ROOT, seconds)},\n$i.$ending\n")
                }
            }
            append("#EXT-X-ENDLIST\n")
        }

    private suspend fun pass(
        call: ApplicationCall,
        entry: Entry,
        part: Int?,
        upstream: Response,
    ) = upstream.use {
        PASSED.forEach { name -> upstream.header(name)?.let { call.response.header(name, it) } }
        call.respond(
            object : OutgoingContent.WriteChannelContent() {
                override val status = HttpStatusCode.fromValue(upstream.code)
                override val contentType = upstream.header("Content-Type")?.let { runCatching { ContentType.parse(it) }.getOrNull() }
                override val contentLength = upstream.header("Content-Length")?.toLongOrNull()

                override suspend fun writeTo(channel: ByteWriteChannel) {
                    val start = startOf(upstream)
                    val buffer = ByteArray(64 * 1024)
                    var source = upstream
                    var sent = 0L
                    var stalls = 0
                    try {
                        while (true) {
                            val read =
                                try {
                                    withContext(Dispatchers.IO) { source.body.byteStream().read(buffer) }
                                } catch (e: IOException) {
                                    if (part != null || ++stalls > MAX_STALLS) throw e
                                    source.close()
                                    source = goOn(entry, start + sent, contentLength?.let { start + it - 1 }) ?: throw e
                                    Logger.i(TAG, "a copy stalled and goes on")
                                    continue
                                }
                            if (read < 0) break
                            channel.writeFully(buffer, 0, read)
                            sent += read
                        }
                    } finally {
                        source.close()
                    }
                }
            },
        )
    }

    /** The rest of a file from byte [at], or null when the server doesn't give exactly that. */
    private suspend fun goOn(
        entry: Entry,
        at: Long,
        last: Long?,
    ): Response? {
        val rest = open(entry, null, "bytes=$at-${last ?: ""}")
        if (rest.code == 206 && startOf(rest) == at) return rest
        rest.close()
        return null
    }

    private fun startOf(response: Response): Long =
        response.header("Content-Range")?.let { FIRST_BYTE.find(it) }?.groupValues?.get(1)?.toLongOrNull() ?: 0

    private companion object {
        const val TAG = "Addons"
        const val KEPT = 24
        const val STALL_SEC = 10L
        const val MAX_STALLS = 3
        val FIRST_BYTE = Regex("bytes\\s+(\\d+)-")
        const val UNKNOWN_SEC = 600.0
        val EXPIRED = setOf(401, 403, 404, 410)
        val PASSED = listOf("Content-Range", "Accept-Ranges")
    }
}
