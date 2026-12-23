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
import okhttp3.Request
import okhttp3.Response
import org.simpmusic.fork.addonplay.files.CopyFile
import org.simpmusic.fork.addonplay.files.CopyFiles
import org.simpmusic.fork.addonplay.files.CopyLink
import org.simpmusic.fork.addonplay.play.ReadyCopy
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.Transport
import org.simpmusic.fork.addons.parts.CopyParts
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
    private val copies = CopyFiles(client, KEPT_FILES)

    /** One copy as mpv knows it. */
    private class Entry(val link: CopyLink) {
        /** Of [partsOf]; read again when the link was renewed. */
        var parts: CopyParts? = null
        var partsOf: AddonCopy? = null
    }

    private val token = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    /** Enough for the songs loaded at any time; older ones have been played. */
    private class Latest : LinkedHashMap<Int, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Int, Entry>) = size > KEPT
    }

    private val entries = Latest()

    /** Apart, so that many comparisons don't push out the song that plays. */
    private val compared = Latest()
    private var count = 0

    private val port: Int by lazy(::start)

    /** What mpv opens for [ready]. */
    fun link(ready: ReadyCopy): String = add(entries, ready.copy, Entry(CopyLink({ ready.copy }, { renew(ready) })))

    /** For the comparison, before a copy is anyone's. */
    fun link(copy: AddonCopy): String = add(compared, copy, Entry(CopyLink({ copy }, { false })))

    private fun add(
        to: Latest,
        copy: AddonCopy,
        entry: Entry,
    ): String {
        val id = synchronized(entries) { (++count).also { to[it] = entry } }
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
        val entry = call.parameters["id"]?.toIntOrNull()?.let { synchronized(entries) { entries[it] ?: compared[it] } }
        if (call.parameters["token"] != token || entry == null) return call.respond(HttpStatusCode.NotFound)
        val name = call.parameters["name"].orEmpty()
        try {
            if (name == "list.m3u8") {
                call.respondText(playlist(partsOf(entry)), ContentType("application", "vnd.apple.mpegurl"))
            } else {
                val part = name.substringBefore('.').toIntOrNull()
                if (part == null && giveFile(call, entry)) return
                val range = call.request.headers[HttpHeaders.Range]
                pass(call, copies.open(entry.link.renew) { request(entry, part, range) })
            }
        } catch (e: IOException) {
            // The player left, as it does at every seek, or it asks for the rest again.
            if (call.response.isCommitted) return
            // The class alone: the message can hold the address.
            Logger.w(TAG, "a copy couldn't be read: ${e.javaClass.simpleName}")
            call.respond(HttpStatusCode.BadGateway)
        }
    }

    private suspend fun giveFile(
        call: ApplicationCall,
        entry: Entry,
    ): Boolean {
        val range = call.request.headers[HttpHeaders.Range]
        val asked = range?.let { RANGE.matchEntire(it.trim()) ?: return false }
        val from = asked?.groupValues?.get(1)?.toLong() ?: 0
        val file = copies.of(entry.link, from) ?: return false
        file.users.incrementAndGet()
        try {
            giveFile(call, file, range, from, asked?.groupValues?.get(2)?.toLongOrNull())
        } finally {
            file.users.decrementAndGet()
        }
        return true
    }

    private suspend fun giveFile(
        call: ApplicationCall,
        file: CopyFile,
        range: String?,
        from: Long,
        to: Long?,
    ) {
        if (from >= file.size) {
            call.response.header(HttpHeaders.ContentRange, "bytes */${file.size}")
            return call.respond(HttpStatusCode.RequestedRangeNotSatisfiable)
        }
        val last = minOf(to ?: Long.MAX_VALUE, file.size - 1)
        val buffer = ByteArray(64 * 1024)
        // Before anything is said to the player, so that a server that fails is known as one.
        var read = file.read(from, buffer, minOf(buffer.size.toLong(), last + 1 - from).toInt())
        call.response.header(HttpHeaders.AcceptRanges, "bytes")
        if (range != null) call.response.header(HttpHeaders.ContentRange, "bytes $from-$last/${file.size}")
        call.respond(
            object : OutgoingContent.WriteChannelContent() {
                override val status = if (range != null) HttpStatusCode.PartialContent else HttpStatusCode.OK
                override val contentType = file.type?.let { runCatching { ContentType.parse(it) }.getOrNull() }
                override val contentLength = last + 1 - from

                override suspend fun writeTo(channel: ByteWriteChannel) {
                    var at = from
                    while (true) {
                        channel.writeFully(buffer, 0, read)
                        at += read
                        if (at > last) break
                        read = file.read(at, buffer, minOf(buffer.size.toLong(), last + 1 - at).toInt())
                    }
                }
            },
        )
    }

    /** @param part of a copy in pieces; null for a whole file. */
    private suspend fun request(
        entry: Entry,
        part: Int?,
        range: String?,
    ): Request {
        val copy = entry.link.copy()
        val piece = part?.let { partsOf(entry).parts.getOrNull(it) ?: throw IOException("no such part") }
        val request = CopyParts.request(copy, piece?.url ?: copy.url, piece?.offset ?: 0, piece?.length)
        // A part that is itself a range of a file is always read whole.
        if (range != null && piece?.isWhole != false) request.header("Range", range)
        return request.build()
    }

    private suspend fun partsOf(entry: Entry): CopyParts {
        val copy = entry.link.copy()
        entry.parts?.takeIf { entry.partsOf === copy }?.let { return it }
        return withContext(Dispatchers.IO) { CopyParts.of(copy, copies.http) }.also {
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
        upstream: Response,
    ) = upstream.use {
        PASSED.forEach { name -> upstream.header(name)?.let { call.response.header(name, it) } }
        call.respond(
            object : OutgoingContent.WriteChannelContent() {
                override val status = HttpStatusCode.fromValue(upstream.code)
                override val contentType = upstream.header("Content-Type")?.let { runCatching { ContentType.parse(it) }.getOrNull() }
                override val contentLength = upstream.header("Content-Length")?.toLongOrNull()

                override suspend fun writeTo(channel: ByteWriteChannel) {
                    val source = upstream.body.byteStream()
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = withContext(Dispatchers.IO) { source.read(buffer) }
                        if (read < 0) break
                        channel.writeFully(buffer, 0, read)
                    }
                }
            },
        )
    }

    private companion object {
        const val TAG = "Addons"
        const val KEPT = 24
        const val KEPT_FILES = 5
        val RANGE = Regex("bytes=(\\d+)-(\\d*)")
        const val UNKNOWN_SEC = 600.0
        val PASSED = listOf("Content-Range", "Accept-Ranges")
    }
}
