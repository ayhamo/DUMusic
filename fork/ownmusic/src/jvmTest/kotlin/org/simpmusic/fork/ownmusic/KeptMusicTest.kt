/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.simpmusic.fork.ownmusic.kept.FileFetcher
import org.simpmusic.fork.ownmusic.kept.KeptList
import org.simpmusic.fork.ownmusic.kept.KeptMusic
import org.simpmusic.fork.ownmusic.kept.KeptWait
import org.simpmusic.fork.ownmusic.kept.Link
import org.simpmusic.fork.ownmusic.kept.keptGate
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Scan
import org.simpmusic.fork.sources.ScanProgress
import org.simpmusic.fork.sources.ScanResult
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.media.LocationOpener
import org.simpmusic.fork.sources.model.ItemKind
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeptMusicTest {
    private val folder = Files.createTempDirectory("kept").toFile()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val server = TestLibrary()
    private val gate = MutableStateFlow<KeptWait?>(null)
    private var room = Long.MAX_VALUE
    private val album = KeptList(key(ItemKind.Album, "A"), "A")
    private val mix = KeptList(key(ItemKind.Playlist, "Mix"), "Mix")

    private fun kept() = KeptMusic(folder, FileFetcher(LocationOpener(OkHttpClient())) { room }, gate, MutableStateFlow(0), scope) { server }
        .also { it.start() }

    private suspend fun KeptMusic.settled() = withTimeout(10_000) { awaitIdle() }

    private fun onDisk() = folder.resolve("songs").listFiles().orEmpty().size

    @AfterTest
    fun clean() {
        scope.cancel()
        folder.deleteRecursively()
    }

    @Test
    fun anAlbumIsKeptAndStillThereAfterARestart(): Unit = runBlocking {
        server.albums["A"] = listOf(song("1"), song("2"), song("3"))
        val kept = kept()
        kept.keep(album)
        kept.settled()
        assertEquals("bytes", kept.song(key(ItemKind.Song, "2"))?.readText())
        val state = kept.state.first { it.whole }
        assertEquals(3 to 15L, state.have to state.bytes)

        server.off = true
        val again = kept()
        assertNotNull(again.song(key(ItemKind.Song, "3")))
        assertEquals(3, again.all.value.single().songs.size)
    }

    @Test
    fun followsTheServer(): Unit = runBlocking {
        server.lists["Mix"] = listOf(song("1"), song("2"))
        val kept = kept()
        kept.keep(mix)
        kept.settled()
        server.lists["Mix"] = listOf(song("2"), song("3"))
        kept.sync()
        kept.settled()
        assertNull(kept.song(key(ItemKind.Song, "1")))
        assertNotNull(kept.song(key(ItemKind.Song, "3")))
        assertEquals(2, onDisk())
    }

    @Test
    fun aCutShortListingOnlyAdds(): Unit = runBlocking {
        server.lists["Mix"] = listOf(song("1"), song("2"))
        val kept = kept()
        kept.keep(mix)
        kept.settled()
        server.claimed = 3
        server.lists["Mix"] = listOf(song("3"))
        kept.sync()
        kept.settled()
        assertEquals(setOf("1", "2", "3"), kept.all.value.single().songs.mapTo(HashSet()) { it.title })
        assertEquals(3, onDisk())
    }

    @Test
    fun errorsAndADeletedListDropNothing(): Unit = runBlocking {
        server.albums["A"] = listOf(song("1"))
        val kept = kept()
        kept.keep(album)
        kept.settled()
        server.off = true
        kept.sync()
        kept.settled()
        assertEquals("The server doesn't answer", kept.state.first { it.problem != null }.problem)
        assertNotNull(kept.song(key(ItemKind.Song, "1")))

        server.off = false
        server.albums.clear()
        kept.sync()
        kept.settled()
        assertTrue(kept.all.value.single().gone)
        assertNotNull(kept.song(key(ItemKind.Song, "1")))
    }

    /** What KeptMusicWorker does in an app that is already running. */
    @Test
    fun askingAgainAfterAFailedRoundFetchesTheRest(): Unit = runBlocking {
        server.albums["A"] = listOf(song("1"))
        server.off = true
        val kept = kept()
        kept.keep(album)
        kept.settled()
        server.off = false
        kept.start()
        kept.settled()
        assertEquals(0, onDisk())
        kept.goOn()
        kept.settled()
        assertEquals(1, onDisk())
    }

    @Test
    fun goingOnDoesntReadAFreshListAgain(): Unit = runBlocking {
        server.lists["Mix"] = listOf(song("1"), song("2"))
        val kept = kept()
        kept.keep(mix)
        kept.settled()
        server.lists["Mix"] = listOf(song("2"), song("3"))
        kept.goOn()
        kept.settled()
        assertNotNull(kept.song(key(ItemKind.Song, "1")))
        assertNull(kept.song(key(ItemKind.Song, "3")))
        kept.sync()
        kept.settled()
        assertNull(kept.song(key(ItemKind.Song, "1")))
        assertNotNull(kept.song(key(ItemKind.Song, "3")))
    }

    @Test
    fun aSilentServerIsAskedForOneCoverOnly(): Unit = runBlocking {
        server.albums["A"] = (1..10).map { song("$it").copy(cover = key(ItemKind.Album, "cover $it")) }
        server.coversOff = true
        val kept = kept()
        kept.keep(album)
        kept.settled()
        assertEquals(10, onDisk())
        // once a round, and there may be a second one when the request comes while the first is still going
        assertTrue(server.coversAsked.get() in 1..2)
    }

    @Test
    fun aFullDeviceIsAskedForOneCoverOnly(): Unit = runBlocking {
        server.albums["A"] = (1..10).map { song("$it") }
        val kept = kept()
        kept.keep(album)
        kept.settled()
        server.albums["A"] = (1..10).map { song("$it").copy(cover = key(ItemKind.Album, "cover $it")) }
        room = 1000
        kept.sync()
        kept.settled()
        assertEquals(10, onDisk())
        assertTrue(server.coversAsked.get() in 1..2)
    }

    @Test
    fun aReplacedFileIsFetchedAgain(): Unit = runBlocking {
        server.albums["A"] = listOf(song("1"))
        val kept = kept()
        kept.keep(album)
        kept.settled()
        val before = kept.song(key(ItemKind.Song, "1"))
        server.albums["A"] = listOf(song("1", size = 6))
        kept.sync()
        kept.settled()
        assertTrue(kept.song(key(ItemKind.Song, "1")) != before)
        assertEquals(1, onDisk())
    }

    @Test
    fun oneBrokenSongDoesntStopTheOthers(): Unit = runBlocking {
        server.albums["A"] = listOf(song("1"), song("2"), song("3"))
        server.broken += "1"
        val kept = kept()
        kept.keep(album)
        kept.settled()
        assertEquals(2, kept.state.first { it.have == 2 && it.problem != null }.have)
        assertFalse(kept.state.value.whole)
    }

    @Test
    fun aSongInTwoListsGoesWithTheLast(): Unit = runBlocking {
        val shared = song("1")
        server.albums["A"] = listOf(shared, song("2"))
        server.lists["Mix"] = listOf(shared)
        val kept = kept()
        kept.keep(album)
        kept.keep(mix)
        kept.settled()
        kept.remove(album.key)
        assertNotNull(kept.song(shared.key))
        assertNull(kept.song(key(ItemKind.Song, "2")))
        kept.remove(mix.key)
        assertEquals(0, onDisk())
    }

    @Test
    fun aSongTakenOffStaysOffUntilKeptAgain(): Unit = runBlocking {
        server.albums["A"] = listOf(song("1"), song("2"))
        val kept = kept()
        kept.keep(album)
        kept.settled()
        kept.remove(key(ItemKind.Song, "1"))
        kept.sync()
        kept.settled()
        assertNull(kept.song(key(ItemKind.Song, "1")))
        kept.keep(KeptList(key(ItemKind.Song, "1"), "1"))
        kept.settled()
        assertNotNull(kept.song(key(ItemKind.Song, "1")))
        assertEquals(1, kept.all.value.size)
    }

    @Test
    fun aSongByItselfIsKept(): Unit = runBlocking {
        server.albums["A"] = listOf(song("1"), song("2"))
        val kept = kept()
        kept.keep(KeptList(key(ItemKind.Song, "1"), "1"))
        kept.settled()
        assertEquals(listOf("1"), server.streamed)
        assertNotNull(kept.song(key(ItemKind.Song, "1")))
    }

    @Test
    fun waitsForWifi(): Unit = runBlocking {
        gate.value = KeptWait.Wifi
        server.albums["A"] = listOf(song("1"))
        val kept = kept()
        kept.keep(album)
        kept.settled()
        assertEquals(KeptWait.Wifi, kept.state.first { it.waiting != null }.waiting)
        assertEquals(emptyList(), server.streamed)
        gate.value = null
        kept.state.first { it.have == 1 }
    }

    @Test
    fun theGateFollowsNetworkAndSettings(): Unit = runBlocking {
        suspend fun at(link: Link, mobile: Boolean = false, offline: Boolean = false) = keptGate(flowOf(link), flowOf(mobile), flowOf(offline)).first()
        assertEquals(null, at(Link.Free))
        assertEquals(KeptWait.Wifi, at(Link.Metered))
        assertEquals(null, at(Link.Metered, mobile = true))
        assertEquals(KeptWait.Network, at(Link.None, mobile = true))
        assertEquals(KeptWait.OfflineMode, at(Link.Free, offline = true))
    }

    @Test
    fun stopsWhenTheDeviceIsFull(): Unit = runBlocking {
        room = 1000
        server.albums["A"] = (1..20).map { song("$it") }
        val kept = kept()
        kept.keep(album)
        kept.settled()
        assertEquals("There isn't enough room left on this device", kept.state.first { it.problem != null }.problem)
        // two at once, and a second round when the request comes while the first look round is still going
        assertTrue(server.streamed.size <= 4)
        assertEquals(0, onDisk())
    }

    @Test
    fun anUnreadableListDeletesNoSongs(): Unit = runBlocking {
        server.albums["A"] = listOf(song("1"))
        val kept = kept()
        kept.keep(album)
        kept.settled()
        folder.resolve("kept.json").writeText("{broken")
        val after = kept()
        assertEquals(emptyList(), after.all.value)
        after.keep(KeptList(key(ItemKind.Song, "none"), "none"))
        after.settled()
        assertEquals(1, onDisk())
        after.removeAll()
        assertEquals(0, onDisk())
    }

    @Test
    fun aFolderIsComparedAgainWhenItsScanIsOver(): Unit = runBlocking {
        val looking = MutableStateFlow(ScanProgress())
        val share = object : MusicSource by server {
            override val info = SourceInfo("test", SourceKind.WebDav, "Test")
            override val scan = object : Scan {
                override val progress = looking
                override val changes: Flow<Unit>? = null

                override suspend fun run(): ScanResult = error("not in this test")
            }
        }
        val ended = MutableStateFlow(0)
        server.albums["A"] = listOf(song("1"), song("2"))
        val kept = KeptMusic(folder, FileFetcher(LocationOpener(OkHttpClient())) { room }, gate, ended, scope) { share }
        kept.start()
        kept.keep(album)
        kept.settled()

        looking.value = ScanProgress(running = true)
        server.albums["A"] = listOf(song("2"), song("3"))
        kept.sync()
        kept.settled()
        // The scan may not have come to the first song yet.
        assertNotNull(kept.song(key(ItemKind.Song, "1")))
        assertNotNull(kept.song(key(ItemKind.Song, "3")))

        looking.value = ScanProgress()
        withTimeout(10_000) {
            ended.subscriptionCount.first { it > 0 }
            ended.value++
            while (kept.song(key(ItemKind.Song, "1")) != null) delay(5)
        }
        assertNotNull(kept.song(key(ItemKind.Song, "3")))
    }
}
