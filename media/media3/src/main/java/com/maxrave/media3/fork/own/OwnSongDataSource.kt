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
package com.maxrave.media3.fork.own

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import com.maxrave.common.fork.isOwnSong
import com.maxrave.common.fork.isOwnStation
import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.ownmusic.OwnStreams
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.OpenedBytes
import org.simpmusic.fork.sources.media.holdsMessage
import java.io.IOException

/** Opens the user's own songs by itself and leaves every other one to [youTube]. */
@UnstableApi
internal class OwnSongDataSource private constructor(
    private val youTube: DataSource,
    private val context: Context,
    private val cache: Cache,
    private val streams: Lazy<OwnStreams>,
) : DataSource {
    private val listeners = mutableListOf<TransferListener>()
    private var opened: DataSource? = null

    override fun addTransferListener(listener: TransferListener) {
        listeners += listener
        youTube.addTransferListener(listener)
    }

    override fun open(spec: DataSpec): Long {
        val id = spec.key?.takeIf(::isOwnSong)
        val source = if (id == null) youTube else own(id)
        opened = source
        return source.open(if (id == null) spec else own(spec))
    }

    // Both are filled in by own(id), just before the song is opened.
    private var location: MediaLocation? = null

    private fun own(id: String): DataSource {
        val found = runBlocking { streams.value.locate(id) }
        location = found
        val source =
            if (found is MediaLocation.Local) {
                DefaultDataSource(context, false)
            } else if (isOwnStation(id)) {
                OwnBytesDataSource(id, found, streams.value) // never into the cache: it has no end
            } else {
                dropMessage(found.cacheKey)
                CacheDataSource
                    .Factory()
                    .setCache(cache)
                    .setUpstreamDataSourceFactory { OwnBytesDataSource(id, found, streams.value) }
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    .createDataSource()
            }
        return source.also { new -> listeners.forEach(new::addTransferListener) }
    }

    /** An older version stored a server's error as the song; then it is asked for anew. */
    private fun dropMessage(key: String) {
        val start = cache.getCachedSpans(key).firstOrNull()?.takeIf { it.position == 0L }?.file ?: return
        val isMessage =
            try {
                start.holdsMessage()
            } catch (_: IOException) {
                false // the cache has just let go of it
            }
        if (isMessage) cache.removeResource(key)
    }

    /** The cache keeps addresses beside the bytes, so it is given the song's id and never the real one, which can hold a login. */
    private fun own(spec: DataSpec): DataSpec {
        val found = checkNotNull(location)
        val uri = if (found is MediaLocation.Local) Uri.parse(found.uri) else spec.uri
        return spec.buildUpon().setUri(uri).setKey(found.cacheKey).build()
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int = checkNotNull(opened).read(buffer, offset, length)

    override fun getUri(): Uri? = opened?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = opened?.responseHeaders.orEmpty()

    override fun close() {
        opened?.close()
        opened = null
    }

    class Factory(
        private val youTube: DataSource.Factory,
        private val context: Context,
        private val cache: Cache,
        private val streams: Lazy<OwnStreams>,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = OwnSongDataSource(youTube.createDataSource(), context, cache, streams)
    }
}

/** One own song's bytes from its server. */
@UnstableApi
private class OwnBytesDataSource(
    private val id: String,
    private val location: MediaLocation,
    private val streams: OwnStreams,
) : BaseDataSource(true) {
    private var bytes: OpenedBytes? = null
    private var uri: Uri? = null
    private var left = C.LENGTH_UNSET.toLong()

    override fun open(spec: DataSpec): Long {
        transferInitializing(spec)
        val opened = streams.open(id, location, spec.position)
        bytes = opened
        uri = spec.uri
        val rest = opened.length?.let { (it - spec.position).coerceAtLeast(0) }
        left =
            when {
                spec.length != C.LENGTH_UNSET.toLong() -> minOf(spec.length, rest ?: Long.MAX_VALUE)
                else -> rest ?: C.LENGTH_UNSET.toLong()
            }
        transferStarted(spec)
        return left
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        if (length == 0) return 0
        if (left == 0L) return C.RESULT_END_OF_INPUT
        val wanted = if (left < 0) length else minOf(length.toLong(), left).toInt()
        val read = checkNotNull(bytes).input.read(buffer, offset, wanted)
        if (read < 0) return C.RESULT_END_OF_INPUT
        if (left > 0) left -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        val open = bytes ?: return
        bytes = null
        uri = null
        open.close()
        transferEnded()
    }
}
