/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.logger.Logger
import fork.analysis.PcmFile
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The decoded songs of the mix that the overview shows, kept while it does: Preview and every edit then only need the mix
 * made anew, which takes a second or two. For the adapter's service thread only.
 */
internal class SongsAhead(
    private val scope: CoroutineScope,
    private val decode: suspend (GenericMediaItem, File) -> PcmFile?,
    private val temporary: File,
) {
    private class Song(val id: String, val pcm: Deferred<PcmFile?>) {
        /** A song is read by one mix at a time, and deleted by none that is read. */
        val lock = Mutex()
    }

    private val songs = ArrayList<Song>()
    private var number = 0

    /** Keeps the songs of [items], and only those. */
    fun keep(items: List<GenericMediaItem>) {
        val ids = items.map { it.mediaId }
        songs.filter { it.id !in ids }.forEach(::release)
        for (item in items) {
            if (songs.any { it.id == item.mediaId }) continue
            temporary.mkdirs()
            val file = File(temporary, "ahead${number++}.pcm")
            songs +=
                Song(
                    item.mediaId,
                    scope.async {
                        try {
                            decode(item, file)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Logger.w("Automix", "${item.mediaId} can't be decoded ahead: $e")
                            null
                        }
                    },
                )
        }
    }

    /** [use]s the song when it is kept and could be decoded; null when not. */
    suspend fun <T : Any> with(id: String, use: suspend (PcmFile) -> T?): T? {
        val song = songs.firstOrNull { it.id == id } ?: return null
        return song.lock.withLock {
            val pcm = if (song in songs) song.pcm.await() else null
            if (pcm == null) {
                songs -= song // the next to ask tries again
                null
            } else {
                use(pcm)
            }
        }
    }

    fun holds(id: String) = songs.any { it.id == id }

    private fun release(song: Song) {
        songs -= song
        if (!song.pcm.isCompleted) song.pcm.cancel()
        scope.launch { song.lock.withLock { if (!song.pcm.isCancelled) song.pcm.await()?.close() } }
    }
}
