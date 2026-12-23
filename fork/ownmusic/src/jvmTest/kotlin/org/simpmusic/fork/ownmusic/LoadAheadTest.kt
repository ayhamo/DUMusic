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

import com.maxrave.domain.fork.OwnSongFailureMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.simpmusic.fork.ownmusic.kept.FileFetcher
import org.simpmusic.fork.ownmusic.kept.Link
import org.simpmusic.fork.ownmusic.play.LoadAhead
import org.simpmusic.fork.ownmusic.play.MobileQuality
import org.simpmusic.fork.sources.media.LocationOpener
import org.simpmusic.fork.sources.media.StreamQuality
import org.simpmusic.fork.sources.model.ItemKind
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LoadAheadTest {
    private val folder = Files.createTempDirectory("ahead").toFile()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val server = TestLibrary().apply { albums["A"] = (1..12).map { song("$it") } }
    private var on = true
    private var quality: StreamQuality = StreamQuality.Original
    private val opener = LocationOpener(OkHttpClient())
    private val ahead = LoadAhead(folder, FileFetcher(opener), scope, { on }, { quality }, isHere = { it.item == "kept" }) { server }

    private fun id(name: String) = key(ItemKind.Song, name).toString()

    @AfterTest
    fun clean() {
        scope.cancel()
        folder.deleteRecursively()
    }

    @Test
    fun theNextSongIsHereBeforeItsTurn(): Unit = runBlocking {
        ahead.prepare(id("1"))
        assertEquals("bytes", ahead.song(key(ItemKind.Song, "1"))?.readText())
        ahead.prepare(id("1"))
        assertEquals(listOf("1"), server.streamed)
    }

    @Test
    fun nothingIsFetchedWithoutNeed(): Unit = runBlocking {
        ahead.prepare("dQw4w9WgXcQ")
        ahead.prepare(id("kept"))
        on = false
        ahead.prepare(id("1"))
        assertEquals(emptyList(), server.streamed)
    }

    @Test
    fun aSongThatFailsDoesntHoldUpThePlayer(): Unit = runBlocking {
        server.broken += "1"
        ahead.prepare(id("1"))
        assertNull(ahead.song(key(ItemKind.Song, "1")))
    }

    @Test
    fun onlyTheLastFewStay(): Unit = runBlocking {
        (1..12).forEach {
            ahead.prepare(id("$it"))
            Thread.sleep(5)
        }
        assertEquals(8, folder.list()?.size)
        assertNotNull(ahead.song(key(ItemKind.Song, "12")))
        assertNull(ahead.song(key(ItemKind.Song, "1")))
    }

    @Test
    fun onWifiTheConvertedOneIsReplaced(): Unit = runBlocking {
        quality = StreamQuality.Converted(128, "mp3")
        ahead.prepare(id("1"))
        quality = StreamQuality.Original
        ahead.prepare(id("1"))
        assertEquals(2, server.qualities.size)
        assertEquals(1, folder.list()?.size)
    }

    @Test
    fun lessQualityOnlyOnMobileData(): Unit = runBlocking {
        suspend fun at(link: Link, chosen: Int?) = MobileQuality({ flowOf(link) }, flowOf(chosen)).of(server)
        assertEquals(StreamQuality.Converted(192, "mp3"), at(Link.Metered, 192))
        assertEquals(StreamQuality.Original, at(Link.Free, 192))
        assertEquals(StreamQuality.Original, at(Link.Metered, null))
    }

    @Test
    fun aSongStaysAtTheQualityItBeganWith(): Unit = runBlocking {
        var now = 0L
        quality = StreamQuality.Converted(128, "mp3")
        val streams = OwnStreams(opener, OwnSongFailureMemory(), { now }, qualityOf = { quality }) { server }
        streams.locate(id("1"))
        quality = StreamQuality.Original
        now += 10 * 60_000
        streams.locate(id("1"))
        now += 40 * 60_000
        streams.locate(id("1"))
        assertEquals(listOf(StreamQuality.Converted(128, "mp3"), StreamQuality.Converted(128, "mp3"), StreamQuality.Original), server.qualities.toList())
    }

    @Test
    fun nothingStaysOfARemovedSource(): Unit = runBlocking {
        ahead.prepare(id("1"))
        ahead.clear()
        assertNull(ahead.song(key(ItemKind.Song, "1")))
        assertEquals(0, folder.list()?.size)
    }
}
