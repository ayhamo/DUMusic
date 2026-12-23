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
package org.simpmusic.fork.subsonic

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.ktor.http.Parameters
import io.ktor.http.parseQueryString
import java.io.Closeable
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

/** A real HTTP server on this machine that gives prepared answers, in order, and notes what it was asked. */
class MockSubsonicServer : Closeable {
    class Request(val method: String, val path: String, val query: String, val body: String) {
        val endpoint: String get() = path.substringAfterLast('/')

        /** From the address and the form body alike, as Navidrome reads them. */
        val params: Parameters = parseQueryString(listOf(query, body).filter { it.isNotEmpty() }.joinToString("&"))
    }

    private class Reply(val status: Int, val body: String, val headers: Map<String, String>, val delayMs: Long)

    private val replies = ConcurrentLinkedQueue<Reply>()
    private val received = ConcurrentLinkedQueue<Request>()
    private val threads = Executors.newCachedThreadPool()

    // 127.0.0.1 and not "localhost", which also names ::1, where nothing listens.
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = threads
        createContext("/", ::handle)
        start()
    }

    val url: String get() = "http://127.0.0.1:${server.address.port}"

    val requests: List<Request> get() = received.toList()

    /** A file from `resources/answers`. */
    fun answer(name: String) = reply(resource(name))

    fun fail(code: Int, message: String, version: String = "1.16.1") =
        reply("""{"subsonic-response":{"status":"failed","version":"$version","type":"navidrome","error":{"code":$code,"message":"$message"}}}""")

    fun reply(body: String, status: Int = 200, headers: Map<String, String> = emptyMap(), delayMs: Long = 0) {
        replies += Reply(status, body, headers, delayMs)
    }

    private fun handle(exchange: HttpExchange) = exchange.use {
        val body = it.requestBody.readBytes().decodeToString()
        received += Request(it.requestMethod, it.requestURI.path, it.requestURI.rawQuery.orEmpty(), body)
        val reply = replies.poll() ?: Reply(500, "nothing prepared", emptyMap(), 0)
        if (reply.delayMs > 0) Thread.sleep(reply.delayMs)
        reply.headers.forEach { (name, value) -> it.responseHeaders.add(name, value) }
        val bytes = reply.body.encodeToByteArray()
        it.sendResponseHeaders(reply.status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        it.responseBody.write(bytes)
    }

    override fun close() {
        server.stop(0)
        threads.shutdownNow()
    }

    private fun resource(name: String): String =
        checkNotNull(javaClass.getResource("/answers/$name.json")) { "no answer $name" }.readText()
}
