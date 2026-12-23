/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.canvas

import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.canvas.CanvasResult
import com.maxrave.domain.data.player.AppOnScreen
import com.maxrave.domain.extension.isSong
import com.maxrave.domain.extension.toGenericMediaItem
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.utils.toSongEntity
import com.maxrave.simpmusic.Platform
import com.maxrave.simpmusic.expect.isOnUnmeteredNetwork
import com.maxrave.simpmusic.getPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Runs the canvas and best part lookups of the playing song. A new song ends those of the one before. */
class PlayingCanvas(
    private val player: MediaPlayerHandler,
    private val canvas: SongCanvas,
    private val bestParts: BestParts,
) {
    private var scope: CoroutineScope? = null
    private var show: (songId: String, CanvasResult?) -> Unit = { _, _ -> }
    private var canvasJob: Job? = null
    private var partJob: Job? = null

    val song: SongEntity? get() = player.nowPlayingState.value.songEntity

    val durationSeconds: Int
        get() = song?.durationSeconds?.takeIf { it > 0 } ?: (player.getPlayerDuration().coerceAtLeast(0) / 1000).toInt()

    val positionMs: Long get() = player.getProgress().coerceAtLeast(0)

    /** Lookups run in [scope] and hand their answer to [show]; so does a new choice for the playing song. */
    fun attach(
        scope: CoroutineScope,
        show: (songId: String, CanvasResult?) -> Unit,
    ) {
        this.scope = scope
        this.show = show
        scope.launch {
            canvas.changes.filter { it == song?.videoId }.collect { findCanvas(durationSeconds) }
        }
    }

    fun findCanvas(durationSeconds: Int) {
        canvasJob?.cancel()
        val playing = song ?: return
        canvasJob =
            scope?.launch {
                show(playing.videoId, canvas.find(playing, durationSeconds))
                prepareNext()
            }
    }

    fun findBestPart() {
        partJob?.cancel()
        val songId = song?.videoId ?: return
        partJob = scope?.launch { bestParts.follow(songId, durationSeconds * 1000L) { positionMs } }
    }

    fun stop() {
        canvasJob?.cancel()
        partJob?.cancel()
        canvas.clearShown()
        bestParts.clear()
    }

    /** The next two songs, one after the other, and only where data costs nothing. */
    private suspend fun prepareNext() {
        for (step in 1..SONGS_AHEAD) {
            delay(WAIT_MS)
            AppOnScreen.onScreen.first { it }
            if (getPlatform() != Platform.Desktop && !isOnUnmeteredNetwork()) return
            // Read again each time: the queue may have changed while the last loop was made.
            val tracks = player.queueData.value?.data?.listTracks.orEmpty()
            val track = tracks.getOrNull(player.currentOrderIndex() + step) ?: return
            if (track.toGenericMediaItem().isSong()) canvas.prepare(track.toSongEntity(), track.durationSeconds ?: 0)
        }
    }

    private companion object {
        const val SONGS_AHEAD = 2
        const val WAIT_MS = 8_000L
    }
}
