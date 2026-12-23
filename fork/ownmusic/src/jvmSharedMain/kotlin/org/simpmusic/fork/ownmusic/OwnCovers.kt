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

import coil3.ImageLoader
import coil3.Uri
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.size.Dimension
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okio.Buffer
import okio.source
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.media.LocationOpener
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.isMessage
import org.simpmusic.fork.sources.model.SourceKey
import java.io.File
import java.io.IOException

/** The pictures of the user's own music. */
class OwnCovers(
    private val opener: LocationOpener,
    /** The picture's file, when it was kept on this device. */
    private val onDevice: (SourceKey) -> File? = { null },
    private val sourceOf: suspend (SourceKey) -> MusicSource?,
) {
    suspend fun locate(cover: SourceKey, sizePx: Int?): MediaLocation {
        onDevice(cover)?.let { return MediaLocation.Local(it.toURI().toString(), "$cover:kept") }
        val source = sourceOf(cover) ?: throw SourceException(Problem.NotFound, "The place this picture is from was removed")
        return source.cover(cover, sizePx)
    }

    suspend fun load(location: MediaLocation): ByteArray = runInterruptible(Dispatchers.IO) {
        opener.open(location).use { opened ->
            val bytes = Buffer()
            opened.input.source().use { input ->
                while (input.read(bytes, 64 * 1024L) >= 0) {
                    if (bytes.size > MAX_BYTES) throw IOException("The picture is too large")
                }
            }
            if (bytes.exhausted()) throw IOException("The picture is empty")
            bytes.readByteArray()
        }
    }

    private companion object {
        const val MAX_BYTES = 32L * 1024 * 1024
    }
}

/** Lets Coil show addresses made by [ownCoverText]. [covers] is only asked for once there is one to show. */
class OwnCoverFetcher private constructor(
    private val cover: SourceKey,
    private val options: Options,
    private val diskCache: DiskCache?,
    private val covers: OwnCovers,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val location = covers.locate(cover, sizePx())
        read(location.cacheKey)?.let { return it }
        val bytes = covers.load(location)
        if (options.diskCachePolicy.writeEnabled) write(location.cacheKey, bytes)
        return SourceFetchResult(ImageSource(Buffer().write(bytes), options.fileSystem), mimeType = null, DataSource.NETWORK)
    }

    /** One of a few sizes, so a list and the player share pictures instead of each having its own. */
    private fun sizePx(): Int? {
        val wanted = maxOf((options.size.width as? Dimension.Pixels)?.px ?: 0, (options.size.height as? Dimension.Pixels)?.px ?: 0)
        return if (wanted == 0) SIZES.last() else SIZES.firstOrNull { it >= wanted } ?: SIZES.last()
    }

    private fun read(key: String): FetchResult? {
        if (!options.diskCachePolicy.readEnabled) return null
        val cache = diskCache ?: return null
        val snapshot = cache.openSnapshot(key) ?: return null
        // Stored by an older version, when a server's error was taken for the picture.
        val start = ByteArray(256)
        val count = try {
            cache.fileSystem.read(snapshot.data) { read(start) }
        } catch (_: IOException) {
            0
        }
        if (count <= 0 || isMessage(start, count)) {
            snapshot.close()
            cache.remove(key)
            return null
        }
        val source = ImageSource(snapshot.data, cache.fileSystem, key, snapshot)
        return SourceFetchResult(source, mimeType = null, DataSource.DISK)
    }

    private fun write(key: String, bytes: ByteArray) {
        val cache = diskCache ?: return
        val editor = cache.openEditor(key) ?: return
        try {
            cache.fileSystem.write(editor.data) { write(bytes) }
            cache.fileSystem.write(editor.metadata) {}
            editor.commit()
        } catch (_: IOException) {
            editor.abort()
        }
    }

    class Factory(private val covers: () -> OwnCovers) : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? =
            ownCoverOf(data.toString())?.let { OwnCoverFetcher(it, options, imageLoader.diskCache, covers()) }
    }

    private companion object {
        val SIZES = listOf(160, 320, 640, 1200)
    }
}
