/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.common.LOCAL_PLAYLIST_ID
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.data.player.LiveStreamRegistry
import com.maxrave.domain.extension.toGenericMediaItem
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.domain.repository.LocalPlaylistRepository
import com.maxrave.domain.repository.SongRepository
import com.maxrave.domain.utils.isEndlessQueueId
import com.maxrave.domain.utils.toTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** The songs of the queue with those of its playlist that the player hasn't loaded yet. Changes nothing in the queue. */
class WholeQueue(
    private val player: MediaPlayerHandler,
    private val songs: SongRepository,
    private val playlists: LocalPlaylistRepository,
) {
    /** Whether a mix or crossfade is playing. */
    val mixing: Flow<Boolean> get() = player.controlState.map { it.isCrossfading }.distinctUntilChanged()

    /** Each once: the playing song, the ones after it, the rest of its playlist. A radio has no rest. On the player's thread. */
    suspend fun songs(): List<GenericMediaItem> {
        val queue = player.queueData.value?.data ?: return emptyList()
        val at = player.currentOrderIndex().coerceAtLeast(0)
        val all = queue.listTracks.drop(at).toMutableList()
        if (queue.playlistId?.isEndlessQueueId() != true) {
            rest(queue, MOST_SONGS - all.size, all)
            all += queue.listTracks.take(at)
        }
        return withContext(Dispatchers.Default) {
            all
                .distinctBy { it.videoId }
                .filter { it.videoId.isNotBlank() && !LiveStreamRegistry.isLive(it.videoId) }
                .take(MOST_SONGS)
                .mapNotNull { runCatching { it.toGenericMediaItem() }.getOrNull() }
        }
    }

    /** Adds to [into] what comes before a page fails. */
    private suspend fun rest(queue: QueueData.Data, most: Int, into: MutableList<Track>) {
        val id = queue.playlistId ?: return
        try {
            if (id.startsWith(LOCAL_PLAYLIST_ID)) {
                val own = id.removePrefix(LOCAL_PLAYLIST_ID).toLongOrNull() ?: return
                into += playlists.getFullPlaylistTracks(own).map { it.toTrack() }
                return
            }
            val seen = HashSet<String>()
            var next = queue.continuation
            var found = 0
            while (!next.isNullOrEmpty() && seen.add(next) && found < most) {
                val (tracks, more) = songs.getContinueTrack(id, next).lastOrNull() ?: return
                into += tracks ?: return
                found += tracks.size
                next = more
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
    }

    companion object {
        const val MOST_SONGS = 10_000
    }
}
