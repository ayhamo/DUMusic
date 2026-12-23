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
package org.simpmusic.fork.spotify

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.ktor.http.Parameters
import io.ktor.http.parseQueryString
import java.io.Closeable
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

/** A real HTTP server on this machine in Spotify's place. [answer] decides what it says; it notes what it was asked. */
class MockSpotify(var answer: (Request) -> Reply = { Reply(404) }) : Closeable {
    class Request(val method: String, val path: String, query: String, val body: String, val headers: Map<String, String>) {
        val query: Parameters = parseQueryString(query)
        val login: String get() = headers["authorization"].orEmpty().removePrefix("Bearer ")
        override fun toString() = "$method $path"
    }

    class Reply(val status: Int, val body: String = "{}", val headers: Map<String, String> = emptyMap())

    private val received = ConcurrentLinkedQueue<Request>()
    private val next = ConcurrentLinkedQueue<Reply>()
    private val threads = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = threads
        createContext("/", ::handle)
        start()
    }

    val url: String get() = "http://127.0.0.1:${server.address.port}"
    val requests: List<Request> get() = received.toList()

    /** Said once before [answer] is asked again. */
    fun once(status: Int, body: String = "{}", vararg headers: Pair<String, String>) {
        next += Reply(status, body, headers.toMap())
    }

    private fun handle(exchange: HttpExchange) = exchange.use { call ->
        val request = Request(
            call.requestMethod,
            call.requestURI.path,
            call.requestURI.rawQuery.orEmpty(),
            call.requestBody.readBytes().decodeToString(),
            call.requestHeaders.entries.associate { it.key.lowercase() to it.value.first() },
        )
        received += request
        val reply = next.poll() ?: runCatching { synchronized(this) { answer(request) } }.getOrElse { Reply(500, it.toString()) }
        reply.headers.forEach { (name, value) -> call.responseHeaders.add(name, value) }
        val bytes = reply.body.encodeToByteArray()
        call.sendResponseHeaders(reply.status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        call.responseBody.write(bytes)
    }

    override fun close() {
        server.stop(0)
        threads.shutdownNow()
    }
}
