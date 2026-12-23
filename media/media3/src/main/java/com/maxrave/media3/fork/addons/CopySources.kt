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
package com.maxrave.media3.fork.addons

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.StreamKey
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifest
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.ParsingLoadable
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.simpmusic.fork.addonplay.files.CopyFile
import org.simpmusic.fork.addonplay.files.CopyFiles
import org.simpmusic.fork.addonplay.files.CopyLink
import org.simpmusic.fork.addonplay.play.ReadyCopy
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.Transport
import java.io.InputStream
import java.io.InterruptedIOException
import kotlin.math.abs

/**
 * Opens addon copies. Files are kept while they may be needed ([CopyFiles]); nothing goes through the app's audio cache. A media item never
 * carries the real address, which may hold a key and which media sessions could see: only [PLACEHOLDER], and the
 * copy itself as its tag, which stays inside the app.
 */
@OptIn(UnstableApi::class)
internal class CopySources(private val http: OkHttpClient, private val renew: suspend (ReadyCopy) -> Boolean) {
    private val files = CopyFiles(http, KEPT_FILES)

    /** [ready] as the song [item], on YouTube's clock. */
    fun playing(item: MediaItem, ready: ReadyCopy): MediaSource {
        val tagged = item.buildUpon().setUri(PLACEHOLDER).setCustomCacheKey(null).setTag(ready).build()
        val source = source(tagged, ready.copy.transport, ready.copy.representationId) { link(ready) }
        val offsetUs = Math.round(ready.offsetSec * 1_000_000)
        return if (abs(offsetUs) < SAME_US) source else ShiftedMediaSource(source, offsetUs)
    }

    /** [copy] by its own times, for the comparison. */
    fun plain(copy: AddonCopy): MediaSource = source(MediaItem.fromUri(PLACEHOLDER), copy.transport, copy.representationId) { FixedLink(copy) }

    private fun source(item: MediaItem, transport: Transport, representationId: String?, link: () -> Link): MediaSource {
        val data = DataSource.Factory { CopyDataSource(http, files.takeIf { transport == Transport.FILE }, link()) }
        // YouTube takes over sooner than Media3 would give up.
        val patience = DefaultLoadErrorHandlingPolicy(1)
        return when (transport) {
            Transport.FILE -> ProgressiveMediaSource.Factory(data, EXTRACTORS).setLoadErrorHandlingPolicy(patience).createMediaSource(item)
            Transport.HLS -> HlsMediaSource.Factory(data).setLoadErrorHandlingPolicy(patience).createMediaSource(item)
            Transport.DASH ->
                DashMediaSource.Factory(data)
                    .setManifestParser(OneRepresentation(representationId))
                    .setLoadErrorHandlingPolicy(patience)
                    .createMediaSource(item)
        }
    }

    private fun link(ready: ReadyCopy) = object : Link {
        override val copy get() = ready.copy

        override fun renewed(): Boolean = runBlocking { renew(ready) }
    }

    /** Where the bytes are now. */
    interface Link {
        val copy: AddonCopy

        /** Asked when the server no longer accepts the address. */
        fun renewed(): Boolean
    }

    private class FixedLink(override val copy: AddonCopy) : Link {
        override fun renewed() = false
    }

    companion object {
        val PLACEHOLDER: Uri = Uri.parse("addon://copy")
        private const val SAME_US = 1000L
        private const val KEPT_FILES = 3

        /** An MP3's own table of times is a guess; its frames aren't. */
        private val EXTRACTORS = DefaultExtractorsFactory().setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)
    }
}

/** Reads the copy behind [CopySources.PLACEHOLDER], and the parts a playlist names. Each address gets the copy's own headers. */
@OptIn(UnstableApi::class)
private class CopyDataSource(http: OkHttpClient, private val files: CopyFiles?, private val link: CopySources.Link) : DataSource {
    private val wire = OkHttpDataSource.Factory(http).createDataSource()

    /** Set while a file is read that is kept. */
    private var file: CopyFile? = null
    private var at = 0L
    private var left = 0L

    override fun open(dataSpec: DataSpec): Long {
        val main = dataSpec.uri == CopySources.PLACEHOLDER
        if (main && files != null) {
            val whole = CopyLink({ link.copy }) { link.renewed() }
            waiting { files.of(whole, dataSpec.position) }?.let { return open(it, dataSpec) }
        }
        return try {
            wire.open(real(dataSpec, main))
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            if (!main || e.responseCode !in EXPIRED || !link.renewed()) throw e
            wire.open(real(dataSpec, main = true))
        }
    }

    private fun open(
        kept: CopyFile,
        spec: DataSpec,
    ): Long {
        if (spec.position > kept.size) throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        kept.users.incrementAndGet()
        file = kept
        at = spec.position
        left = if (spec.length == C.LENGTH_UNSET.toLong()) kept.size - at else minOf(spec.length, kept.size - at)
        return left
    }

    /** Media3 ends a load by interrupting its thread. */
    private fun <T> waiting(work: suspend () -> T): T =
        try {
            runBlocking { work() }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException()
        }

    private fun real(spec: DataSpec, main: Boolean): DataSpec {
        val copy = link.copy
        val home = Uri.parse(copy.url)
        val uri = if (main) home else spec.uri
        // A sign-in is for the host it was made for.
        val headers = copy.requestHeaders.filterKeys { uri.host == home.host || !it.equals("Authorization", ignoreCase = true) }
        return spec.buildUpon().setUri(uri).setHttpRequestHeaders(headers).build()
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        val kept = file ?: return wire.read(buffer, offset, length)
        if (length == 0) return 0
        if (left == 0L) return C.RESULT_END_OF_INPUT
        val read = waiting { kept.read(at, buffer, minOf(length.toLong(), left).toInt(), offset) }
        at += read
        left -= read
        return read
    }

    /** The real one: a playlist's parts are named relative to it. */
    override fun getUri(): Uri? = if (file != null) Uri.parse(link.copy.url) else wire.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        file?.let { kept -> kept.type?.let { mapOf("Content-Type" to listOf(it)) }.orEmpty() } ?: wire.responseHeaders

    override fun addTransferListener(transferListener: TransferListener) = wire.addTransferListener(transferListener)

    override fun close() {
        file?.users?.decrementAndGet()
        file = null
        wire.close()
    }

    private companion object {
        val EXPIRED = setOf(401, 403, 404, 410)
    }
}

/** Leaves only the Representation that was checked, so the player can't change to another one. */
@OptIn(UnstableApi::class)
private class OneRepresentation(private val id: String?) : ParsingLoadable.Parser<DashManifest> {
    private val parser = DashManifestParser()

    override fun parse(
        uri: Uri,
        inputStream: InputStream,
    ): DashManifest {
        val all = parser.parse(uri, inputStream)
        if (id == null) return all
        for (set in all.getPeriod(0).adaptationSets.withIndex()) {
            val place = set.value.representations.indexOfFirst { it.format.id == id }
            if (place >= 0) return all.copy(listOf(StreamKey(0, set.index, place)))
        }
        return all
    }
}
