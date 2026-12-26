/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork

import android.content.Context
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.SimpleCache
import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.logger.Logger
import com.maxrave.media3.extension.isFullyCached
import com.maxrave.media3.service.download.DownloadUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * YouTube songs whose stored bytes are damaged: played again from the cache, they would fail for ever.
 *
 * That such bytes are dropped and fetched again follows Metrolist (https://github.com/MetrolistGroup/Metrolist,
 * GPL-3.0). The code is ours. The user's own songs never come here.
 */
@UnstableApi
internal class DamagedSongs(
    private val context: Context,
    private val playerCache: SimpleCache,
    private val downloadCache: SimpleCache,
    private val downloads: DownloadUtils,
) {
    private val fetchedAgain = RecentSongs(FETCH_AGAIN_AFTER_MS)

    /** Whether [error] is a reason to fetch [videoId] again. Yes only once in a while: fresh bytes that fail too are not the fault of the cache. */
    fun mayFetchAgain(
        videoId: String,
        error: PlaybackException,
    ): Boolean = isUnreadable(error.errorCode) && isStored(videoId) && context.isOnline() && fetchedAgain.add(videoId)

    /**
     * Lets go of what is stored of [videoId], so that it is streamed. A finished download is replaced only when
     * [downloadToo]. True when the song had been stored whole.
     */
    suspend fun drop(
        videoId: String,
        downloadToo: Boolean,
    ): Boolean =
        withContext(Dispatchers.IO) {
            if (!context.isOnline()) return@withContext false
            val keys = keysOf(videoId)
            val whole = keys.any { downloadCache.isFullyCached(it, 0L) || playerCache.isFullyCached(it, 0L) }
            Logger.w("DamagedSongs", "The stored bytes of $videoId can't be played, fetching them again")
            keys.forEach(playerCache::removeResource)
            if (downloadToo) downloads.downloadAgain(videoId)
            whole
        }

    private fun isStored(videoId: String): Boolean =
        keysOf(videoId).any { downloadCache.getCachedSpans(it).isNotEmpty() || playerCache.getCachedSpans(it).isNotEmpty() }

    private fun keysOf(videoId: String) = listOf(videoId, MERGING_DATA_TYPE.VIDEO + videoId)

    private companion object {
        const val FETCH_AGAIN_AFTER_MS = 60 * 60_000L
    }
}

/** Errors that damaged bytes cause. A decoder that is missing or busy is the device's matter, not theirs. */
internal fun isUnreadable(errorCode: Int): Boolean =
    when (errorCode) {
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        -> true
        else -> false
    }
