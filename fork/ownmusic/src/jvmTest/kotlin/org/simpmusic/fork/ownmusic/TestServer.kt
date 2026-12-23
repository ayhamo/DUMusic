/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.StreamQuality
import org.simpmusic.fork.sources.model.AlbumOrder
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SongOrder
import org.simpmusic.fork.sources.model.SourceKey
import java.io.Closeable
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/** A server on this machine with one file, which wants a login and may hang up in the middle of an answer. */
class TestServer(private val file: ByteArray, private val ranges: Boolean = true) : Closeable {
    /** How many answers stop halfway. */
    @Volatile
    var hangUps = 0

    /** The `Range` of every request. */
    val asked = CopyOnWriteArrayList<String?>()

    private val threads = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = threads
        createContext("/", ::answer)
        start()
    }

    val location get() = MediaLocation.Http("http://127.0.0.1:${server.address.port}/song", mapOf("X-Login" to "test"), "test:7")

    private fun answer(exchange: HttpExchange) {
        val range = exchange.requestHeaders.getFirst("Range")
        asked += range
        if (exchange.requestHeaders.getFirst("X-Login") != "test") return exchange.sendResponseHeaders(401, -1).also { exchange.close() }
        val from = if (ranges) range?.removePrefix("bytes=")?.substringBefore('-')?.toInt() ?: 0 else 0
        if (from >= file.size) return exchange.sendResponseHeaders(416, -1).also { exchange.close() }
        if (ranges) exchange.responseHeaders.add("Content-Range", "bytes $from-${file.size - 1}/${file.size}")
        exchange.sendResponseHeaders(if (ranges) 206 else 200, (file.size - from).toLong())
        val end = if (hangUps > 0) from + (file.size - from) / 2 else file.size
        if (hangUps > 0) hangUps--
        runCatching {
            exchange.responseBody.write(file, from, end - from)
            exchange.responseBody.flush()
        }
        exchange.close()
    }

    override fun close() {
        server.stop(0)
        threads.shutdownNow()
    }
}

/** A source with nothing but songs that all are at [location]. */
class TestSource(private val location: () -> MediaLocation) : MusicSource {
    override val info = SourceInfo("test", SourceKind.WebDav, "Test")
    override val songOrders = listOf(SongOrder.Name)
    override val albumOrders = listOf(AlbumOrder.Name)

    override suspend fun stream(song: SourceKey, quality: StreamQuality) = location()

    override suspend fun cover(cover: SourceKey, sizePx: Int?) = location()

    override suspend fun check() = Unit

    override suspend fun songs(order: SongOrder, page: Page) = error("not in this test")

    override suspend fun albums(order: AlbumOrder, page: Page) = error("not in this test")

    override suspend fun artists(page: Page) = error("not in this test")

    override suspend fun song(key: SourceKey) = error("not in this test")

    override suspend fun album(key: SourceKey) = error("not in this test")

    override suspend fun artist(key: SourceKey) = error("not in this test")

    override suspend fun search(query: String, page: Page) = error("not in this test")
}
