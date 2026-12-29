/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.Closeable
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** A real HTTP server on this machine. [answer] decides what each request gets; all requests are kept. */
class MockServer(private val answer: (Request) -> Reply) : Closeable {
    class Request(val method: String, val url: HttpUrl, val headers: Map<String, String>, val body: String) {
        val path: String get() = url.encodedPath

        fun query(name: String): String? = url.queryParameter(name)

        fun header(name: String): String? = headers[name.lowercase()]
    }

    class Reply(val status: Int, val body: ByteArray = ByteArray(0), val headers: Map<String, String> = emptyMap()) {
        constructor(body: String, status: Int = 200) : this(status, body.encodeToByteArray())
    }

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

    private fun handle(exchange: HttpExchange) = exchange.use {
        val headers = it.requestHeaders.entries.associate { (name, values) -> name.lowercase() to values.joinToString() }
        val body = it.requestBody.readBytes().decodeToString()
        val request = Request(it.requestMethod, (url + it.requestURI.toASCIIString()).toHttpUrl(), headers, body)
        received += request
        val reply = answer(request)
        reply.headers.forEach { (name, value) -> it.responseHeaders.add(name, value) }
        it.sendResponseHeaders(reply.status, if (reply.body.isEmpty()) -1 else reply.body.size.toLong())
        it.responseBody.write(reply.body)
    }

    override fun close() {
        server.stop(0)
        threads.shutdownNow()
    }

    companion object {
        fun notFound() = Reply(404)

        /** Answers only once [count] requests wait at the same time, so whoever asks one after the other gets errors. */
        fun together(count: Int, answer: (Request) -> Reply): (Request) -> Reply {
            val waiting = ConcurrentHashMap.newKeySet<Request>()
            val all = CountDownLatch(count)
            return { request ->
                if (waiting.add(request)) all.countDown()
                if (all.await(5, TimeUnit.SECONDS)) answer(request) else Reply(500)
            }
        }

        /** [bytes] as a server that knows ranges sends them. */
        fun file(bytes: ByteArray, request: Request): Reply {
            val range = Regex("bytes=(\\d+)-(\\d+)").matchEntire(request.header("Range").orEmpty()) ?: return Reply(200, bytes)
            val from = range.groupValues[1].toInt()
            if (from >= bytes.size) return Reply(416)
            val to = minOf(range.groupValues[2].toInt(), bytes.size - 1)
            return Reply(206, bytes.copyOfRange(from, to + 1), mapOf("Content-Range" to "bytes $from-$to/${bytes.size}"))
        }
    }
}
