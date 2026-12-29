/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import com.maxrave.domain.data.entities.DownloadState
import com.maxrave.domain.fork.OwnSongFailureMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.simpmusic.fork.ownmusic.kept.FileFetcher
import org.simpmusic.fork.ownmusic.kept.KeptList
import org.simpmusic.fork.ownmusic.kept.KeptMusic
import org.simpmusic.fork.ownmusic.kept.KeptView
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.media.LocationOpener
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.model.AlbumOrder
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SourceKey
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

/** "Downloaded music only", and a server that is off. */
class KeptViewTest {
    private val folder = Files.createTempDirectory("view").toFile()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val server = TestLibrary().apply {
        albums["A"] = listOf(song("1", album = "A"), song("2", album = "A"))
        albums["B"] = listOf(song("3", album = "B"))
        lists["Mix"] = listOf(song("3", album = "B"), song("1", album = "A"))
    }
    private var offline = false
    private val opener = LocationOpener(OkHttpClient())
    private val kept = KeptMusic(folder, FileFetcher(opener), MutableStateFlow(null), MutableStateFlow(0), scope) { server }.also { it.start() }
    private val library = OwnLibrary(KeptView(kept) { offline }) { server }

    private fun keepMix() = runBlocking {
        kept.keep(KeptList(key(ItemKind.Playlist, "Mix"), "Mix"))
        kept.awaitIdle()
    }

    private suspend fun titles(list: OwnList) = library.list(server, list, null, AlbumOrder.MostPlayed, Page()).items.map { it.key.item }

    @AfterTest
    fun clean() {
        scope.cancel()
        folder.deleteRecursively()
    }

    @Test
    fun offlineTheLibraryIsWhatIsKept() = runBlocking {
        keepMix()
        assertEquals(listOf("1", "2", "3"), titles(OwnList.Songs))
        offline = true
        server.off = true
        assertEquals(listOf("1", "3"), titles(OwnList.Songs))
        assertEquals(listOf("A", "B"), titles(OwnList.Albums))
        assertEquals(listOf("Mix"), titles(OwnList.Playlists))
        assertEquals(listOf("3", "1"), library.page(key(ItemKind.Playlist, "Mix")).songs.map { it.title })
        assertEquals(listOf("1"), library.page(key(ItemKind.Album, "A")).songs.map { it.title })
    }

    @Test
    fun aServerThatIsOffStillShowsItsKeptPages() = runBlocking<Unit> {
        keepMix()
        server.off = true
        assertEquals(2, library.page(key(ItemKind.Playlist, "Mix")).songs.size)
        assertEquals("The server doesn't answer", assertFailsWith<SourceException> { library.page(key(ItemKind.Album, "C")) }.message)
    }

    @Test
    fun keptSongsPlayFromTheirFileAndOthersNotAtAll() = runBlocking<Unit> {
        keepMix()
        val streams = OwnStreams(opener, OwnSongFailureMemory(), onDevice = kept::song, offline = { offline }) { server }
        val one = key(ItemKind.Song, "1").toString()
        val two = key(ItemKind.Song, "2").toString()
        assertIs<MediaLocation.Local>(streams.locate(one))
        assertEquals("bytes", streams.open(one).use { it.input.readBytes().decodeToString() })
        assertIs<MediaLocation.Reader>(streams.locate(two))
        streams.forget()
        offline = true
        assertIs<MediaLocation.Local>(streams.locate(one))
        assertFailsWith<SourceException> { streams.locate(two) }
    }

    @Test
    fun keptSongsCountAsDownloaded() = runBlocking {
        keepMix()
        val songs = OwnOnDeviceSongs(kept) { _: SourceKey -> server }
        assertEquals(listOf("3", "1"), songs.kept.first().map { it.title })
        assertEquals(DownloadState.STATE_DOWNLOADED, songs.find(key(ItemKind.Song, "1").toString())?.downloadState)
        assertNull(songs.find(key(ItemKind.Song, "2").toString()))
        songs.remove(key(ItemKind.Song, "3").toString())
        assertEquals(listOf("1"), songs.kept.first().map { it.title })
    }

    @Test
    fun aRemovedSongIsAChange() = runBlocking {
        keepMix()
        val songs = OwnOnDeviceSongs(kept) { _: SourceKey -> server }
        val changes = Channel<Unit>(Channel.UNLIMITED)
        val watching = launch { songs.changes.collect { changes.send(Unit) } }
        withTimeout(10_000) {
            changes.receive()
            songs.remove(key(ItemKind.Song, "3").toString())
            changes.receive()
        }
        watching.cancel()
    }
}
