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

    /**
     * Whether [errorCode] is a reason to fetch [videoId] again; [picture] when it came from decoding the picture. Yes only
     * once in a while: fresh bytes that fail too are not the fault of the cache.
     */
    fun mayFetchAgain(
        videoId: String,
        errorCode: Int,
        picture: Boolean,
    ): Boolean = damagedKeys(videoId, errorCode, picture).any { isDroppable(it, errorCode) } && context.isOnline() && fetchedAgain.add(videoId)

    /**
     * Lets go of the damaged bytes the player cache has of [videoId], so that they are streamed. With [downloadToo] a
     * finished download is played around, and replaced once that is sure to work. True when the song had been stored whole.
     */
    suspend fun drop(
        videoId: String,
        errorCode: Int,
        picture: Boolean,
        downloadToo: Boolean,
    ): Boolean =
        withContext(Dispatchers.IO) {
            if (!context.isOnline()) return@withContext false
            val keys = damagedKeys(videoId, errorCode, picture)
            val whole = keys.any { downloadCache.isFullyCached(it, 0L) || playerCache.isFullyCached(it, 0L) }
            Logger.w("DamagedSongs", "The stored bytes of $videoId can't be played, fetching them again")
            keys.forEach(playerCache::removeResource)
            if (downloadToo && mayReplaceDownload(errorCode) && downloads.isDownloaded(videoId)) {
                AroundDownloads.add(videoId)
                downloads.downloadAgain(videoId)
            }
            whole
        }

    /** Whether the sound of [videoId] plays without a connection. */
    fun hasWholeSound(videoId: String): Boolean = downloadCache.isFullyCached(videoId, 0L) || playerCache.isFullyCached(videoId, 0L)

    private fun isDroppable(
        key: String,
        errorCode: Int,
    ): Boolean {
        val downloaded = downloadCache.getCachedSpans(key).isNotEmpty()
        return if (mayReplaceDownload(errorCode)) downloaded || isInPlayerCache(key) else !downloaded && isInPlayerCache(key)
    }

    private fun isInPlayerCache(key: String) = playerCache.getCachedSpans(key).isNotEmpty()

    private companion object {
        const val FETCH_AGAIN_AFTER_MS = 60 * 60_000L
    }
}

/** Errors that damaged bytes cause. A decoder that is missing or busy is the device's matter, not theirs. */
internal fun isUnreadable(errorCode: Int): Boolean = mayReplaceDownload(errorCode) || errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED

/** Only a file that is broken as a file. A decoder can fail on good bytes too, so its error never costs a download. */
internal fun mayReplaceDownload(errorCode: Int): Boolean =
    errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
        errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED

/** The cache keys in doubt. A decoder's error names the half that failed, a broken file could be either. */
internal fun damagedKeys(
    videoId: String,
    errorCode: Int,
    picture: Boolean,
): List<String> {
    val pictureKey = MERGING_DATA_TYPE.VIDEO + videoId
    return when {
        mayReplaceDownload(errorCode) -> listOf(videoId, pictureKey)
        errorCode != PlaybackException.ERROR_CODE_DECODING_FAILED -> emptyList()
        picture -> listOf(pictureKey)
        else -> listOf(videoId)
    }
}
