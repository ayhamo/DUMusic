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
package org.simpmusic.fork.sources.files

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.simpmusic.fork.sources.LyricsReader
import org.simpmusic.fork.sources.Scan
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.itemOf
import org.simpmusic.fork.sources.library.LibrarySource
import org.simpmusic.fork.sources.library.SongLibrary
import org.simpmusic.fork.sources.lyrics.parseLyrics
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.MemoryReader
import org.simpmusic.fork.sources.media.StreamQuality
import org.simpmusic.fork.sources.media.readAll
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Lyrics
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.notFound
import org.simpmusic.fork.sources.tags.TagReader
import org.simpmusic.fork.sources.tags.decodeText
import java.io.File

/** Music in plain folders: on this PC, on WebDAV or on SMB. Knows what its last [scan] found, also after a restart. */
internal class FileSource(
    override val info: SourceInfo,
    private val tree: FileTree,
    indexFile: File,
    /** How many files to read at once. */
    parallel: Int = 4,
    changes: Flow<Unit>? = null,
) : LibrarySource() {
    private val scanner = FileScan(info.id, tree, FileIndex(indexFile), parallel, changes)

    override val scan: Scan get() = scanner

    override suspend fun check() {
        runInterruptible(Dispatchers.IO) { tree.roots.forEach(tree::list) }
    }

    override suspend fun library(): SongLibrary = scanner.found().let { found -> withContext(Dispatchers.Default) { found.library } }

    override suspend fun stream(song: SourceKey, quality: StreamQuality): MediaLocation {
        val record = record(itemOf(song, ItemKind.Song))
        return tree.location(record.path, "$song:${record.stamp}")
    }

    /** Pictures come in the size they have. */
    override suspend fun cover(cover: SourceKey, sizePx: Int?): MediaLocation {
        val item = itemOf(cover, ItemKind.Cover)
        if (item.startsWith(BESIDE)) {
            val path = item.removePrefix(BESIDE)
            // Other apps can ask for covers too, and get no other file of the user's.
            if (path !in scanner.found().covers) throw notFound("cover")
            return tree.location(path, cover.toString())
        }
        val record = record(item.removePrefix(INSIDE))
        return MediaLocation.Reader("$cover:${record.stamp}") { MemoryReader(picture(record)) }
    }

    override val lyrics = object : LyricsReader {
        /** The `.lrc` file beside the song is the user's own choice, so it goes before what the song file has. */
        override suspend fun lyrics(song: SourceKey): Lyrics? {
            val record = record(itemOf(song, ItemKind.Song))
            return runInterruptible(Dispatchers.IO) {
                record.lyrics?.let { path -> tree.open(path).use { parseLyrics(decodeText(it.readAll(MAX_LYRICS))) } }
                    ?: tree.open(record.path).use { file -> TagReader.read(file).lyrics()?.let(::parseLyrics) }
            }
        }
    }

    private suspend fun record(path: String): FileRecord = scanner.found().byPath[path] ?: throw notFound("song")

    private fun picture(record: FileRecord): ByteArray =
        tree.open(record.path).use { TagReader.read(it).picture() }
            ?: record.cover?.let { path -> tree.open(path).use { it.readAll(MAX_PICTURE) } }
            ?: throw notFound("cover")

    override fun close() = tree.close()

    private companion object {
        const val MAX_LYRICS = 4 * 1024 * 1024
        const val MAX_PICTURE = 24 * 1024 * 1024
    }
}
