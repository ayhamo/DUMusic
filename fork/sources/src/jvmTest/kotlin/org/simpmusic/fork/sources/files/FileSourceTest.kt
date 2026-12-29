/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.files

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.assertProblem
import org.simpmusic.fork.sources.audio
import org.simpmusic.fork.sources.device.LocalTree
import org.simpmusic.fork.sources.inTemporaryFolder
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.MemoryReader
import org.simpmusic.fork.sources.media.RangeReader
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.put
import org.simpmusic.fork.sources.readerBytes
import org.simpmusic.fork.sources.tags.isImage
import java.io.File
import java.net.URI
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileSourceTest {
    /** The real folders, with notes on what was opened and ways to fail. */
    private class SpyTree(vararg folders: File) : FileTree {
        private val real = LocalTree(folders.map { it.path })
        val opened: MutableList<String> = Collections.synchronizedList(mutableListOf())
        var failing: (String) -> SourceException? = { null }
        override val roots get() = real.roots

        override fun list(folder: String) = failing(folder)?.let { throw it } ?: real.list(folder)

        override fun open(path: String) = failing(path)?.let { throw it } ?: real.open(path).also { opened += path.fileName() }

        override fun location(path: String, cacheKey: String) = real.location(path, cacheKey)
    }

    private fun source(tree: FileTree, data: File) =
        FileSource(SourceInfo("device", SourceKind.Device, "PC"), tree, File(data, "index.json"))

    private fun File.music() = File(this, "music")

    @Test
    fun `a folder becomes a library`() = inTemporaryFolder { folder ->
        folder.put("music/Album/CD2/a.flac", audio("full.flac"))
        folder.put("music/Album/cover.png", audio("full.flac"))
        folder.put("music/Loose/02 - Someone - Untagged.mp3", audio("bare.mp3"))
        folder.put("music/Loose/notes.txt")
        val source = source(SpyTree(folder.music()), folder)
        assertEquals(0, source.songs().items.size)

        val result = source.scan.run()
        assertEquals(2 to 2, result.songs to result.filesRead)
        val (tagged, untagged) = source.songs().items
        assertEquals("Größe – 大", tagged.title)
        assertEquals("AC/DC", tagged.artists.single().name)
        assertEquals("flac", tagged.file.extension)
        assertEquals("Untagged", untagged.title)
        assertEquals("Someone", untagged.artists.single().name)
        assertEquals("Test Album", source.albums().items.single().name)
        assertEquals(listOf(tagged), source.album(tagged.albumKey!!).songs)
        assertEquals("Rock", source.genres.all().single().name)
        assertEquals(listOf(tagged), source.search("größe test").songs)
    }

    @Test
    fun `only changed files are read again, also after a restart`() = inTemporaryFolder { folder ->
        folder.put("music/a.flac", audio("full.flac"))
        val b = folder.put("music/b.mp3", audio("v23.mp3"))
        assertTrue(source(SpyTree(folder.music()), folder).scan.run().changed)
        val index = File(folder, "index.json").apply { setLastModified(5_000_000) }

        val tree = SpyTree(folder.music())
        val again = source(tree, folder)
        assertEquals(2, again.songs().items.size)
        val same = again.scan.run()
        assertEquals(0 to false, same.filesRead to same.changed)
        assertEquals(emptyList(), tree.opened)
        assertEquals(5_000_000L, index.lastModified()) // not written again either

        b.setLastModified(b.lastModified() + 5_000)
        folder.put("music/c.ogg", audio("vorbis.ogg"))
        File(folder, "music/a.flac").delete()
        val changed = again.scan.run()
        assertEquals(2 to true, changed.filesRead to changed.changed)
        assertEquals(setOf("b.mp3", "c.ogg"), tree.opened.toSet())
        assertEquals(2, again.songs().items.size)
    }

    @Test
    fun `an index that couldn't be written is written by the next scan`() = inTemporaryFolder { folder ->
        folder.put("music/a.flac", audio("full.flac"))
        val inTheWay = folder.put("index.json/x").parentFile
        val source = source(SpyTree(folder.music()), folder)
        assertEquals(1, source.scan.run().filesRead)
        inTheWay.deleteRecursively()
        assertEquals(false, source.scan.run().changed)
        assertEquals(1, FileIndex(inTheWay).load().size)
    }

    @Test
    fun `tags are written down during a long scan`() = inTemporaryFolder { folder ->
        val opened = AtomicInteger()
        val hanging = CountDownLatch(1)
        val server = object : FileTree {
            override fun list(folder: String) = (1..250).map { TreeEntry("$it.mp3", isFolder = false, size = 1, modifiedMs = 1) }

            override fun open(path: String): RangeReader {
                if (opened.incrementAndGet() > 200) {
                    hanging.countDown()
                    CountDownLatch(1).await()
                }
                return MemoryReader(audio("v23.mp3"))
            }

            override fun location(path: String, cacheKey: String) = MediaLocation.Local(path, cacheKey)
        }
        val index = File(folder, "index.json")
        coroutineScope {
            val scan = launch(Dispatchers.Default) { FileScan("device", server, FileIndex(index), 4, null, saveEveryMs = 0).run() }
            assertTrue(hanging.await(10, TimeUnit.SECONDS))
            assertEquals(200, FileIndex(index).load().count { it.tags != null })
            scan.cancelAndJoin()
        }
    }

    @Test
    fun `an unplugged drive doesn't empty the library`() = inTemporaryFolder { folder ->
        folder.put("music/a.flac", audio("full.flac"))
        folder.put("usb/b.mp3", audio("v23.mp3"))
        val source = source(SpyTree(folder.music(), File(folder, "usb")), folder)
        source.scan.run()
        File(folder, "usb").deleteRecursively()
        val result = source.scan.run()
        assertEquals(2, result.songs)
        assertEquals("usb", result.skippedFolders.single().fileName())
        assertProblem(Problem.NotFound) { source.check() }
    }

    @Test
    fun `a lost connection stops the scan, which goes on later`() = inTemporaryFolder { folder ->
        folder.put("music/a.flac", audio("full.flac"))
        folder.put("music/b.mp3", audio("v23.mp3"))
        val tree = SpyTree(folder.music())
        val source = source(tree, folder)
        tree.failing = { path -> SourceException(Problem.Unreachable, "gone").takeIf { path.endsWith("b.mp3") } }
        assertProblem(Problem.Unreachable) { source.scan.run() }
        assertEquals(setOf("a", "b"), source.songs().items.map { it.title }.toSet())
        assertTrue(!source.scan.progress.value.running)

        tree.failing = { null }
        assertEquals(2, source.scan.run().filesRead)
    }

    @Test
    fun `a file that can't be read is tried again next time`() = inTemporaryFolder { folder ->
        folder.put("music/a.flac", audio("full.flac"))
        val tree = SpyTree(folder.music())
        val source = source(tree, folder)
        tree.failing = { path -> SourceException(Problem.NotAllowed, "locked").takeIf { path.endsWith(".flac") } }
        assertEquals(0, source.scan.run().filesRead)
        tree.failing = { null }
        assertEquals(1, source.scan.run().filesRead)
    }

    @Test
    fun `songs and covers can be opened`() = inTemporaryFolder { folder ->
        val file = folder.put("music/Ä b#c/a.flac", audio("full.flac"))
        folder.put("music/x/song.wav", audio("info.wav"))
        folder.put("music/x/front.jpg", byteArrayOf(1, 2, 3))
        val source = source(SpyTree(folder.music()), folder)
        source.scan.run()
        val (flac, wav) = source.songs().items.sortedBy { it.file.extension }

        val location = assertIs<MediaLocation.Local>(source.stream(flac.key))
        assertEquals(file.canonicalFile, File(URI(location.uri)).canonicalFile)
        assertTrue(isImage(source.cover(flac.cover!!).readerBytes()))
        val beside = assertIs<MediaLocation.Local>(source.cover(wav.cover!!))
        assertContentEquals(byteArrayOf(1, 2, 3), File(URI(beside.uri)).readBytes())

        file.setLastModified(file.lastModified() + 5_000)
        source.scan.run()
        assertNotEquals(location.cacheKey, source.stream(flac.key).cacheKey)
    }

    @Test
    fun `an lrc file goes before the lyrics inside`() = inTemporaryFolder { folder ->
        folder.put("music/a.flac", audio("full.flac"))
        folder.put("music/b.flac", audio("full.flac"))
        folder.put("music/B.LRC", "[00:01.00]mine".encodeToByteArray())
        folder.put("music/c.mp3", audio("bare.mp3"))
        val source = source(SpyTree(folder.music()), folder)
        source.scan.run()
        suspend fun first(name: String) =
            source.lyrics.lyrics(source.songs().items.single { it.key.item.endsWith(name) }.key)?.lines?.first()?.text
        assertEquals("la la", first("a.flac"))
        assertEquals("mine", first("b.flac"))
        assertNull(first("c.mp3"))
    }

    @Test
    fun `keys of others and unknown files are not found`() = inTemporaryFolder { folder ->
        folder.put("secret.txt", byteArrayOf(1))
        folder.music().mkdirs()
        val source = source(SpyTree(folder.music()), folder)
        assertProblem(Problem.NotFound) { source.stream(SourceKey("other", ItemKind.Song, "x")) }
        assertProblem(Problem.NotFound) { source.stream(SourceKey("device", ItemKind.Song, "${folder.path}/secret.txt")) }
        assertProblem(Problem.NotFound) { source.stream(SourceKey("device", ItemKind.Album, "x")) }
    }

    @Test
    fun `a damaged index is only a reason to scan again`() = inTemporaryFolder { folder ->
        folder.put("music/a.flac", audio("full.flac"))
        folder.put("index.json", "{\"version\":1,\"files\":[{".encodeToByteArray())
        val source = source(SpyTree(folder.music()), folder)
        assertEquals(0, source.songs().items.size)
        assertEquals(1, source.scan.run().songs)
    }

    @Test
    fun `an unplugged drive that is all music keeps its songs`() = inTemporaryFolder { folder ->
        var plugged = true
        val drive = object : FileTree {
            override val roots = listOf("E:/")

            override fun list(folder: String): List<TreeEntry> {
                if (!plugged) throw SourceException(Problem.NotFound, "gone")
                return listOf(TreeEntry("E:/a.mp3", isFolder = false, size = 1, modifiedMs = 1))
            }

            override fun open(path: String) = MemoryReader(audio("v23.mp3"))

            override fun location(path: String, cacheKey: String) = MediaLocation.Local(path, cacheKey)
        }
        val source = source(drive, folder)
        assertEquals(1, source.scan.run().songs)
        plugged = false
        assertEquals(1, source.scan.run().songs)
    }

    @Test
    fun `only pictures of songs are covers`() = inTemporaryFolder { folder ->
        folder.put("music/song.wav", audio("info.wav"))
        folder.put("music/front.jpg", byteArrayOf(1))
        val secret = folder.put("secret.jpg", byteArrayOf(1))
        val source = source(SpyTree(folder.music()), folder)
        source.scan.run()
        val cover = source.songs().items.single().cover!!
        source.cover(cover)
        val other = SourceKey(cover.source, ItemKind.Cover, cover.item.replace("music/front.jpg", secret.name))
        assertNotEquals(cover, other)
        assertProblem(Problem.NotFound) { source.cover(other) }
    }

    @Test
    fun `a full disk doesn't stop the scan`() = inTemporaryFolder { folder ->
        folder.put("music/a.flac", audio("full.flac"))
        // Nothing can be written into a folder that is a file.
        val source = source(SpyTree(folder.music()), folder.put("blocked"))
        assertEquals(1, source.scan.run().songs)
        assertEquals(1, source.songs().items.size)
    }

    @Test
    fun `an older index is kept, but for lengths that were made up`() = inTemporaryFolder { folder ->
        val file = folder.put("index.json", """{"version":1,"files":[{"path":"a.mp3","tags":{"title":"A"}},{"path":"b.wma","tags":{"title":"B"}}]}""".encodeToByteArray())
        assertEquals(listOf("a.mp3" to "A", "b.wma" to null), FileIndex(file).load().map { it.path to it.tags?.title })
    }
}
