/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.handler.PlayerEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/** One transition of the queue. [picture] is null while one of the songs isn't analysed. */
class QueueTransition(val from: Track, val to: Track, val picture: TransitionPicture?, val first: Boolean, val last: Boolean) {
    val pair get() = SongPair(from.videoId, to.videoId)
}

/** The transitions between the playing song and the ones after it. Used from the player's thread. */
class QueueTransitions(private val player: MediaPlayerHandler) {
    private val studio get() = TransitionStudio.instance
    private var preview: Job? = null

    /** Says when what [look] gave is old. */
    val changes: Flow<Any?> = combine(player.queueData, player.nowPlaying, TransitionStudio.changes) { queue, song, studio -> Triple(queue, song, studio) }

    /** The pair that starts [ahead] songs after the playing one; null: nothing comes next. */
    suspend fun look(ahead: Int): QueueTransition? {
        val songs = player.queueData.value?.data?.listTracks.orEmpty()
        val at = player.currentOrderIndex() + ahead
        val from = songs.getOrNull(at) ?: return null
        val to = songs.getOrNull(at + 1) ?: return null
        val picture = studio?.look(SongPair(from.videoId, to.videoId), position(ahead))
        return QueueTransition(from, to, picture, first = ahead == 0, last = at + 2 >= songs.size)
    }

    suspend fun change(pair: SongPair, change: TransitionChange) {
        studio?.change(pair, change)
    }

    /** As [TransitionStudio.move]. */
    suspend fun move(pair: SongPair, ahead: Int, outgoing: Boolean, bySec: Double, exact: Boolean): Boolean =
        studio?.move(pair, position(ahead), outgoing, bySec, exact) != false

    /** As [TransitionStudio.preview]. The app's own playback waits meanwhile, and a preview from before ends. */
    suspend fun preview(pair: SongPair, at: (Double) -> Unit): Boolean =
        coroutineScope {
            val before = preview
            preview = coroutineContext.job
            withContext(NonCancellable) { before?.cancelAndJoin() }
            val studio = studio ?: return@coroutineScope false
            val resume = player.controlState.value.isPlaying
            try {
                if (resume) turn(false)
                studio.preview(pair, at)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false // no room left for the songs, for one
            } finally {
                if (resume) turn(true)
            }
        }

    /** Waits until the player did it: the next preview goes by what it says. */
    private suspend fun turn(playing: Boolean) =
        withContext(NonCancellable) {
            if (player.controlState.value.isPlaying != playing) {
                player.onPlayerEvent(PlayerEvent.PlayPause)
                withTimeoutOrNull(1.seconds) { player.controlState.first { it.isPlaying == playing } }
            }
        }

    /** The first song's position; a song that isn't playing yet starts at 0. */
    private fun position(ahead: Int) = if (ahead == 0) player.getProgress().coerceAtLeast(0) / 1000.0 else 0.0
}
