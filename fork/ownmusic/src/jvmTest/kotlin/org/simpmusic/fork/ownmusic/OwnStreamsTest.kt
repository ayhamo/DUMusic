/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import com.maxrave.domain.fork.OwnSongFailure
import com.maxrave.domain.fork.OwnSongFailureMemory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.media.LocationOpener
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.MemoryReader
import org.simpmusic.fork.sources.model.SourceKey
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class OwnStreamsTest {
    private val file = ByteArray(300_000) { (it * 7).toByte() }
    private var now = 0L
    private val failures = OwnSongFailureMemory { now }

    private fun streams(location: () -> MediaLocation) =
        OwnStreams(LocationOpener(OkHttpClient()), failures, { now }) { TestSource(location) }

    @Test
    fun aSongIsReadFromAnyPosition(): Unit = runBlocking {
        TestServer(file).use { server ->
            val streams = streams { server.location }
            streams.open(SONG).use {
                assertEquals(300_000L, it.length)
                assertTrue(it.seekable)
                assertContentEquals(file, it.input.readBytes())
            }
            streams.open(SONG, 299_000).use { assertContentEquals(file.copyOfRange(299_000, 300_000), it.input.readBytes()) }
            streams.open(SONG, 300_000).use { assertEquals(0, it.input.readBytes().size) }
        }
    }

    @Test
    fun onlyAPlayerSaysThatASongPlays(): Unit = runBlocking {
        val played = ArrayList<SourceKey>()
        val streams = OwnStreams(LocationOpener(OkHttpClient()), failures, { now }, onPlay = { played += it }) { TestSource { MediaLocation.Reader("1") { MemoryReader(file) } } }
        streams.locate(SONG, playsNow = false)
        assertEquals(emptyList(), played)
        streams.locate(SONG)
        assertEquals(listOf(SourceKey.parse(SONG)!!), played)
    }

    @Test
    fun aConvertedSongWithoutRangesIsSkippedForward(): Unit = runBlocking {
        TestServer(file, ranges = false).use { server ->
            streams { server.location }.open(SONG, 1000).use {
                assertFalse(it.seekable)
                assertContentEquals(file.copyOfRange(1000, file.size), it.input.readBytes())
            }
        }
    }

    @Test
    fun aDroppedConnectionGoesOnWhereItStopped(): Unit = runBlocking {
        TestServer(file).use { server ->
            server.hangUps = 2
            streams { server.location }.open(SONG).use { assertContentEquals(file, it.input.readBytes()) }
            assertEquals(3, server.asked.size)
        }
    }

    @Test
    fun aServerThatIsOffIsNamedOnceAndNotAskedTwice(): Unit = runBlocking {
        val gone = TestServer(file).use { it.location }
        var asked = 0
        val streams = streams { asked++; gone }
        repeat(2) { assertEquals(Problem.Unreachable, assertFailsWith<SourceException> { streams.open(SONG) }.problem) }
        assertEquals(1, asked)
        assertIs<OwnSongFailure.NoAnswer>(failures.toTell(SONG))
        now = 10_000
        assertFailsWith<SourceException> { streams.open(SONG) }
        assertEquals(2, asked)
    }

    @Test
    fun aRemovedSourceIsSaid(): Unit = runBlocking {
        val streams = OwnStreams(LocationOpener(OkHttpClient()), failures, { now }) { null }
        assertEquals(Problem.Login, assertFailsWith<SourceException> { streams.locate(SONG) }.problem)
        assertEquals(Problem.NotFound, assertFailsWith<SourceException> { streams.locate("dQw4w9WgXcQ") }.problem)
    }

    @Test
    fun aNetworkShareIsReadThroughItsReader(): Unit = runBlocking {
        val streams = streams { MediaLocation.Reader("k") { MemoryReader(file) } }
        streams.open("Video$SONG", 10).use { assertContentEquals(file.copyOfRange(10, file.size), it.input.readBytes()) }
    }

    @Test
    fun songsArePlayedOverHttp1() = assertEquals(listOf(Protocol.HTTP_1_1), OkHttpClient().forPlaying().protocols)

    private companion object {
        const val SONG = "own:song:test:7"
    }
}
