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

import com.maxrave.common.fork.isOwnSong
import com.maxrave.common.fork.isOwnStation
import com.maxrave.domain.data.player.LiveStreamRegistry
import com.maxrave.domain.fork.OwnSongFailureMemory
import com.maxrave.domain.fork.StationTitles
import com.maxrave.domain.utils.isLive
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.simpmusic.fork.ownmusic.radio.IcyInput
import org.simpmusic.fork.ownmusic.radio.OwnRadio
import org.simpmusic.fork.ownmusic.radio.RadioPlaylist
import org.simpmusic.fork.ownmusic.radio.StationInput
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.Radio
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.media.LocationOpener
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceStation
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OwnRadioTest {
    private val paths = CopyOnWriteArrayList<String>()
    private val pages = HashMap<String, (HttpExchange) -> Unit>()
    private val web = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            paths += exchange.requestURI.path
            pages[exchange.requestURI.path]?.invoke(exchange) ?: exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        start()
    }
    private val base = "http://127.0.0.1:${web.address.port}"
    private val id = key(ItemKind.Radio, "7")
    private var address = "$base/live"
    private val server = object : MusicSource by TestLibrary() {
        override val radio = object : Radio {
            override suspend fun stations() = listOf(SourceStation(id, "Jazz FM", address))
        }
    }
    private var offline = false
    private val radio = OwnRadio(OkHttpClient(), { offline }) { server }
    private val streams = OwnStreams(LocationOpener(OkHttpClient()), OwnSongFailureMemory(), radio = radio) { server }

    private fun page(path: String, type: String, body: ByteArray, vararg headers: Pair<String, String>) {
        pages[path] = { exchange ->
            exchange.responseHeaders.add("Content-Type", type)
            headers.forEach { (name, value) -> exchange.responseHeaders.add(name, value) }
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.write(body)
        }
    }

    private fun title(text: String): ByteArray {
        val bytes = "StreamTitle='$text';".encodeToByteArray()
        val blocks = (bytes.size + 15) / 16
        return byteArrayOf(blocks.toByte()) + bytes.copyOf(blocks * 16)
    }

    private fun hear(count: Int): String = runBlocking {
        streams.open(id.toString()).use { opened ->
            assertNull(opened.length)
            assertFalse(opened.seekable)
            opened.input.readNBytes(count).decodeToString()
        }
    }

    @AfterTest
    fun stop() = web.stop(0)

    @Test
    fun titlesAreTakenOutOfTheSound() {
        page("/live", "audio/mpeg", "abcd".encodeToByteArray() + title("Miles - So What") + "efgh".encodeToByteArray() + byteArrayOf(0) + "ijkl".encodeToByteArray(), "icy-metaint" to "4")
        assertEquals("abcdefghijkl", hear(12))
        assertEquals("Miles - So What", StationTitles.of(id.toString()))
        assertNull(StationTitles.of("own:radio:test:8"))
    }

    @Test
    fun theSoundIsFoundBehindPlaylists() {
        page("/live", "audio/x-scpls", "[playlist]\nNumberOfEntries=1\nTitle1=Jazz\nFile1=$base/list.m3u\n".encodeToByteArray())
        page("/list.m3u", "text/plain", "#EXTM3U\n#EXTINF:-1,Jazz\nsound\n".encodeToByteArray())
        page("/sound", "audio/aac", "music".encodeToByteArray())
        assertEquals("music", hear(5))
    }

    @Test
    fun anHlsStationIsOneStream() {
        page("/live", "application/vnd.apple.mpegurl", "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=64000\nlow.m3u8\n#EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=9,BANDWIDTH=128000\nhigh.m3u8\n".encodeToByteArray())
        var asked = 0
        pages["/high.m3u8"] = { exchange ->
            val first = 10 + asked++
            val body = "#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:$first\n#EXT-X-MAP:URI=\"head\"\n${(first..first + 4).joinToString("\n") { "#EXTINF:1,\n$it" }}\n"
            exchange.sendResponseHeaders(200, body.length.toLong())
            exchange.responseBody.write(body.encodeToByteArray())
        }
        page("/head", "video/mp4", "H".encodeToByteArray())
        (10..20).forEach { page("/$it", "video/mp4", "<$it>".encodeToByteArray()) }
        // The three newest pieces first, then each new one once.
        assertEquals("H<12><13><14><15><16>", hear(21))
    }

    @Test
    fun aDroppedStationComesBack() {
        val parts = ArrayDeque(listOf<() -> InputStream>({ ByteArrayInputStream("one".encodeToByteArray()) }, { throw IOException() }, { ByteArrayInputStream("two".encodeToByteArray()) }))
        val input = StationInput(pauseMs = 1) { (parts.removeFirstOrNull() ?: throw IOException()).invoke() }
        assertContentEquals("onetwo".encodeToByteArray(), input.readNBytes(6))
        assertEquals(Problem.Unreachable, assertFailsWith<SourceException> { input.read() }.problem)
    }

    @Test
    fun aStationThatMovedIsAskedForAgain() {
        assertFailsWith<SourceException> { hear(1) }
        address = "$base/new"
        page("/new", "audio/mpeg", "x".encodeToByteArray())
        val fresh = OwnStreams(LocationOpener(OkHttpClient()), OwnSongFailureMemory(), radio = radio) { server }
        assertEquals("x", runBlocking { fresh.open(id.toString()).use { it.input.readNBytes(1).decodeToString() } })
    }

    @Test
    fun noRadioInOfflineMode() = runBlocking<Unit> {
        offline = true
        assertFailsWith<SourceException> { streams.locate(id.toString()) }
        assertEquals(emptyList(), paths)
    }

    @Test
    fun aStationIsAnOwnBroadcast() {
        val track = SourceStation(id, "Jazz FM", address).toTrack("Home")
        assertTrue(isOwnSong(track.videoId) && isOwnStation(track.videoId) && track.isLive)
        assertTrue(LiveStreamRegistry.isLive(track.videoId))
        assertFalse(isOwnStation(key(ItemKind.Song, "7").toString()))
        assertEquals("Home", track.artists?.single()?.name)
    }

    @Test
    fun oddTitlesAndTypes() {
        assertEquals("Guns N' Roses - Don't Cry", IcyInput.titleIn("StreamTitle='Guns N' Roses - Don't Cry';StreamUrl='';"))
        assertEquals("", IcyInput.titleIn("StreamTitle='';"))
        assertNull(IcyInput.titleIn("StreamUrl='x';"))
        assertEquals("Björk", IcyInput.text("Björk".toByteArray(Charsets.ISO_8859_1)))
        assertEquals("Björk", IcyInput.text("Björk".encodeToByteArray() + ByteArray(3)))
        assertFalse(RadioPlaylist.isPlaylist("audio/mpeg", "http://x/live.m3u"))
        assertTrue(RadioPlaylist.isPlaylist("text/plain", "http://x/live.PLS?a=1"))
    }
}
