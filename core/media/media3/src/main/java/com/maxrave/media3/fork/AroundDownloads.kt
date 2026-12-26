/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import com.maxrave.common.MERGING_DATA_TYPE
import java.util.concurrent.ConcurrentHashMap

/** Songs that are streamed although a download of them is there, because its bytes are damaged. */
internal object AroundDownloads {
    /** By song, whether a new download was asked for since. */
    private val songs = ConcurrentHashMap<String, Boolean>()

    fun add(videoId: String) {
        songs[videoId] = false
    }

    /** The new download counts from the next start on: read halfway through a song, it could be in another quality. */
    fun downloadedAnew(videoId: String) {
        songs.replace(videoId, true)
    }

    fun skips(
        key: String,
        position: Long,
    ): Boolean {
        val videoId = key.removePrefix(MERGING_DATA_TYPE.VIDEO)
        if (position == 0L) songs.remove(videoId, true)
        return songs.containsKey(videoId)
    }
}

/** Reads from [usual], which looks into the downloads first, or from [around] for the songs in [AroundDownloads]. */
@UnstableApi
internal class AroundDownloadsDataSource(
    private val usual: DataSource,
    private val around: DataSource,
) : DataSource {
    private var opened: DataSource? = null

    override fun addTransferListener(listener: TransferListener) {
        usual.addTransferListener(listener)
        around.addTransferListener(listener)
    }

    override fun open(spec: DataSpec): Long {
        val source = if (spec.key?.let { AroundDownloads.skips(it, spec.position) } == true) around else usual
        opened = source
        return source.open(spec)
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
}
