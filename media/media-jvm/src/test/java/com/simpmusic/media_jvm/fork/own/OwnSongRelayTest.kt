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

import com.sun.net.httpserver.HttpServer
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.simpmusic.fork.ownmusic.OwnStreams
import org.simpmusic.fork.ownmusic.radio.OwnRadio
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Radio
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.media.LocationOpener
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.MemoryReader
import org.simpmusic.fork.sources.media.StreamQuality
import org.simpmusic.fork.sources.model.AlbumOrder
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SongOrder
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceStation
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class OwnSongRelayTest {
    private val http = OkHttpClient()
    private val song = ByteArray(200_000) { (it * 7).toByte() }

    @Test
    fun aRemovedSourceIsAnErrorForThePlayer() =
        relay { port ->
            assertEquals(502, ask(port, "own:song:gone:1", null).first)
        }

    @Test
    fun aSongComesWholeAndInTheRangesMpvAsksFor() =
        relay(MemorySource(song)) { port ->
            val (code, bytes) = ask(port, "own:song:test:1", null)
            assertEquals(200, code)
            assertArrayEquals(song, bytes)

            val (partCode, part) = ask(port, "own:song:test:1", "bytes=150000-")
            assertEquals(206, partCode)
            assertArrayEquals(song.copyOfRange(150_000, song.size), part)

            assertArrayEquals(song.copyOfRange(10, 20), ask(port, "own:song:test:1", "bytes=10-19").second)
            assertEquals(416, ask(port, "own:song:test:1", "bytes=200000-").first)
        }

    @Test
    fun aStationPlaysWithoutAnEndUntilThePlayerHangsUp() {
        val hungUp = CountDownLatch(1)
        val station =
            HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/") { exchange ->
                    exchange.responseHeaders.add("Content-Type", "audio/mpeg")
                    exchange.sendResponseHeaders(200, 0)
                    try {
                        while (true) {
                            exchange.responseBody.write(ByteArray(4096) { 1 })
                            exchange.responseBody.flush()
                            Thread.sleep(5)
                        }
                    } catch (_: IOException) {
                        hungUp.countDown()
                    }
                }
                start()
            }
        val source =
            object : MusicSource by MemorySource(song) {
                override val radio =
                    object : Radio {
                        override suspend fun stations() =
                            listOf(SourceStation(SourceKey("test", ItemKind.Radio, "1"), "Jazz", "http://127.0.0.1:${station.address.port}/"))
                    }
            }
        try {
            relay(source) { port ->
                val call = http.newCall(Request.Builder().url("http://127.0.0.1:$port/own?id=own:radio:test:1").header("Range", "bytes=0-").build())
                call.execute().use { answer ->
                    assertEquals(200, answer.code)
                    assertEquals(null, answer.header("Accept-Ranges"))
                    answer.body.source().skip(300_000)
                    call.cancel()
                }
                assertTrue(hungUp.await(10, TimeUnit.SECONDS))
            }
        } finally {
            station.stop(0)
        }
    }

    private fun ask(
        port: Int,
        id: String,
        range: String?,
    ): Pair<Int, ByteArray> {
        val request = Request.Builder().url("http://127.0.0.1:$port/own?id=$id")
        range?.let { request.header("Range", it) }
        return http.newCall(request.build()).execute().use { it.code to it.body.bytes() }
    }

    private fun relay(
        source: MusicSource? = null,
        test: (Int) -> Unit,
    ) {
        val port = ServerSocket(0).use { it.localPort }
        val streams = OwnStreams(LocationOpener(http), radio = OwnRadio(http) { source }) { source }
        val relay = OwnSongRelay(streams = { streams }, covers = { error("no covers here") })
        val server =
            embeddedServer(CIO, port = port, host = "127.0.0.1") {
                routing { get("/own") { relay.answer(call, call.request.queryParameters["id"]!!) } }
            }.start(wait = false)
        try {
            test(port)
        } finally {
            server.stop(0, 0)
        }
    }

    private class MemorySource(
        private val song: ByteArray,
    ) : MusicSource {
        override val info = SourceInfo("test", SourceKind.Device, "Test")
        override val songOrders = listOf(SongOrder.Name)
        override val albumOrders = listOf(AlbumOrder.Name)

        override suspend fun stream(
            song: SourceKey,
            quality: StreamQuality,
        ) = MediaLocation.Reader("1") { MemoryReader(this.song) }

        override suspend fun check() = Unit

        override suspend fun songs(
            order: SongOrder,
            page: Page,
        ) = error("not in this test")

        override suspend fun albums(
            order: AlbumOrder,
            page: Page,
        ) = error("not in this test")

        override suspend fun artists(page: Page) = error("not in this test")

        override suspend fun song(key: SourceKey) = error("not in this test")

        override suspend fun album(key: SourceKey) = error("not in this test")

        override suspend fun artist(key: SourceKey) = error("not in this test")

        override suspend fun search(
            query: String,
            page: Page,
        ) = error("not in this test")

        override suspend fun cover(
            cover: SourceKey,
            sizePx: Int?,
        ) = error("not in this test")
    }
}
