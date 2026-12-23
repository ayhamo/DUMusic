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
package org.simpmusic.fork.sources.device

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.simpmusic.fork.sources.DeviceSource
import org.simpmusic.fork.sources.LyricsReader
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.Scan
import org.simpmusic.fork.sources.ScanProgress
import org.simpmusic.fork.sources.ScanResult
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.files.withoutExtension
import org.simpmusic.fork.sources.itemOf
import org.simpmusic.fork.sources.library.LibrarySource
import org.simpmusic.fork.sources.library.SongLibrary
import org.simpmusic.fork.sources.lyrics.parseLyrics
import org.simpmusic.fork.sources.media.ChannelReader
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.MemoryReader
import org.simpmusic.fork.sources.media.RangeReader
import org.simpmusic.fork.sources.media.StreamQuality
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Lyrics
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.notFound
import org.simpmusic.fork.sources.tags.TagReader
import org.simpmusic.fork.sources.tags.decodeText
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/** The phone's own files, for [org.simpmusic.fork.sources.Sources]. The app asks for the permission. */
fun deviceMediaStore(context: Context) = DeviceSource { account, _ -> MediaStoreSource(context.applicationContext, account.info) }

/** What Android's media library has. Android keeps it up to date itself, so a scan here only reads the list again. */
internal class MediaStoreSource(private val context: Context, override val info: SourceInfo) : LibrarySource() {
    private class Loaded(val rows: Map<String, MediaStoreRow>, val library: SongLibrary)

    private val query = MediaStoreQuery(context)
    private val loading = Mutex()

    @Volatile
    private var loaded: Loaded? = null

    override suspend fun check() = query.checkPermission()

    override suspend fun library(): SongLibrary = loaded().library

    private suspend fun loaded(): Loaded = loaded ?: loading.withLock { loaded ?: load() }

    private suspend fun load(): Loaded {
        val rows = runInterruptible(Dispatchers.IO) { query.songs() }
        return withContext(Dispatchers.Default) {
            Loaded(rows.associateBy { it.path }, SongLibrary(info.id, rows.map { it.toSong(info.id) }))
        }.also { loaded = it }
    }

    override val scan = object : Scan {
        override val progress = MutableStateFlow(ScanProgress())

        override suspend fun run(): ScanResult = loading.withLock { load().rows.size.let { ScanResult(songs = it, filesRead = it) } }

        @OptIn(FlowPreview::class)
        override val changes = callbackFlow {
            val observer = object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) {
                    trySend(Unit)
                }
            }
            context.contentResolver.registerContentObserver(MediaStoreQuery.SONGS, true, observer)
            awaitClose { context.contentResolver.unregisterContentObserver(observer) }
        }.debounce(1_500)
    }

    override suspend fun stream(song: SourceKey, quality: StreamQuality): MediaLocation {
        val row = row(itemOf(song, ItemKind.Song))
        return MediaLocation.Local(row.uri().toString(), "$song:${row.stamp()}")
    }

    override suspend fun cover(cover: SourceKey, sizePx: Int?): MediaLocation {
        val row = row(itemOf(cover, ItemKind.Cover))
        return MediaLocation.Reader("$cover:${row.stamp()}") { MemoryReader(picture(row)) }
    }

    override val lyrics = object : LyricsReader {
        override suspend fun lyrics(song: SourceKey): Lyrics? {
            val row = row(itemOf(song, ItemKind.Song))
            return runInterruptible(Dispatchers.IO) {
                besideSong(row) ?: open(row).use { TagReader.read(it).lyrics()?.let(::parseLyrics) }
            }
        }
    }

    /** From Android 11 on an app may only open media files by their path, so the `.lrc` is often out of reach. */
    private fun besideSong(row: MediaStoreRow): Lyrics? = try {
        File(row.path.withoutExtension() + ".lrc").takeIf { it.canRead() }?.let { parseLyrics(decodeText(it.readBytes())) }
    } catch (_: IOException) {
        null
    }

    /** The picture in the file, else what Android has for its album (`…/media/<id>/albumart`). */
    private fun picture(row: MediaStoreRow): ByteArray =
        open(row).use { TagReader.read(it).picture() } ?: translated {
            context.contentResolver.openInputStream(row.uri().buildUpon().appendPath("albumart").build())
                ?.use { it.readBytes() } ?: throw notFound("cover")
        }

    private fun open(row: MediaStoreRow): RangeReader = translated {
        val file: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(row.uri(), "r") ?: throw notFound("song")
        ChannelReader(FileInputStream(file.fileDescriptor).channel, alsoClose = file)
    }

    private suspend fun row(path: String): MediaStoreRow = loaded().rows[path] ?: throw notFound("song")

    private fun MediaStoreRow.uri(): Uri = ContentUris.withAppendedId(MediaStoreQuery.SONGS, id)

    private fun MediaStoreRow.stamp() = "$sizeBytes-$modifiedSeconds"

    private inline fun <T> translated(action: () -> T): T = try {
        action()
    } catch (e: SourceException) {
        throw e
    } catch (e: IOException) {
        throw SourceException(Problem.NotFound, "That file can't be opened any more", e.javaClass.simpleName)
    } catch (_: SecurityException) {
        throw query.noPermission()
    }
}
