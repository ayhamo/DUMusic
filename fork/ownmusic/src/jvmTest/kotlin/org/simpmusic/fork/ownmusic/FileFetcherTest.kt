/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.simpmusic.fork.ownmusic.kept.FileFetcher
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.media.LocationOpener
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.MemoryReader
import org.simpmusic.fork.sources.media.RangeReader
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FileFetcherTest {
    private val folder = Files.createTempDirectory("fetch").toFile()
    private val target = folder.resolve("song.mp3")
    private val fetcher = FileFetcher(LocationOpener(OkHttpClient()))

    @AfterTest
    fun clean() {
        folder.deleteRecursively()
    }

    @Test
    fun aDroppedConnectionGoesOn(): Unit = runBlocking {
        val bytes = ByteArray(300_000) { it.toByte() }
        TestServer(bytes).use { server ->
            server.hangUps = 1
            fetcher.fetch(server.location, target)
        }
        assertContentEquals(bytes, target.readBytes())
        assertEquals(1, folder.list()?.size)
    }

    @Test
    fun halfAFileIsNotKept(): Unit = runBlocking {
        TestServer(ByteArray(300_000) { 7 }, ranges = false).use { server ->
            server.hangUps = 9
            assertFailsWith<SourceException> { fetcher.fetch(server.location, target) }
        }
        val short = object : RangeReader by MemoryReader(byteArrayOf(1, 2, 3)) {
            override val length = 10L
        }
        assertFailsWith<SourceException> { fetcher.fetch(MediaLocation.Reader("short") { short }, target) }
        assertEquals(0, folder.list()?.size)
    }

    @Test
    fun anErrorPageIsNotASong(): Unit = runBlocking {
        for (text in listOf("<html>Sign in</html>", "  {\"error\":1}", "\n\n")) {
            assertFailsWith<SourceException> { fetcher.fetch(MediaLocation.Reader("page") { MemoryReader(text.encodeToByteArray()) }, target) }
        }
        assertEquals(0, folder.list()?.size)
    }
}
