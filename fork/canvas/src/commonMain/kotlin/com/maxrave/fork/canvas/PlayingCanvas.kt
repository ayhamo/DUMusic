/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import com.maxrave.common.fork.isOwnSong
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.canvas.CanvasResult
import com.maxrave.domain.data.player.AppOnScreen
import com.maxrave.domain.extension.isSong
import com.maxrave.domain.extension.toGenericMediaItem
import com.maxrave.domain.fork.FailedClips
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.utils.toSongEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Runs the canvas and best part lookups of the playing song. A new song ends those of the one before. */
class PlayingCanvas(
    private val player: MediaPlayerHandler,
    private val canvas: SongCanvas,
    private val bestParts: BestParts,
    /** Whether loops may be made ahead: only where data costs nothing. */
    private val mayPrepare: () -> Boolean,
) {
    private var scope: CoroutineScope? = null
    private var show: (songId: String, CanvasResult?) -> Unit = { _, _ -> }
    private var canvasJob: Job? = null
    private var partJob: Job? = null

    /** The song's canvas was asked for: its length is known, and it is not live. */
    private var asked = false

    /** Clips of this song that would not play. */
    private var failures = 0

    /** Podcasts, videos and the user's own music have neither a canvas nor a best part. */
    private val isSong: Boolean
        get() = player.nowPlayingState.value.let { it.mediaItem.isSong() && !isOwnSong(it.songEntity?.videoId) }

    val song: SongEntity? get() = player.nowPlayingState.value.songEntity

    val durationSeconds: Int
        get() = song?.durationSeconds?.takeIf { it > 0 } ?: (player.getPlayerDuration().coerceAtLeast(0) / 1000).toInt()

    val positionMs: Long get() = player.getProgress().coerceAtLeast(0)

    /**
     * Lookups run in [scope] and hand their answer to [show]. The playing song is looked up again after a new choice
     * for it, after another order or switch of the sources, and when its clip would not play.
     */
    fun attach(
        scope: CoroutineScope,
        show: (songId: String, CanvasResult?) -> Unit,
    ) {
        this.scope = scope
        this.show = show
        scope.launch {
            canvas.changes.filter { it == song?.videoId }.collect { findCanvas(durationSeconds) }
        }
        scope.launch {
            combine(canvas.settings.order, canvas.settings.sources, ::Pair).distinctUntilChanged().drop(1).collect { (_, on) ->
                FailedClips.clear()
                if (!asked) return@collect
                if (canvas.shown.value?.let { it.source !in on } == true) hide()
                findCanvas(durationSeconds, keepShown = true)
            }
        }
        scope.launch {
            FailedClips.news.filter { it == canvas.shown.value?.picture?.canvasUrl }.collect {
                hide()
                if (++failures <= MAX_FAILURES) findCanvas(durationSeconds)
            }
        }
    }

    private fun hide() {
        val shown = canvas.shown.value ?: return
        canvas.clearShown()
        show(shown.songId, null)
    }

    fun findCanvas(
        durationSeconds: Int,
        keepShown: Boolean = false,
    ) {
        canvasJob?.cancel()
        val playing = song?.takeIf { isSong } ?: return
        asked = true
        canvasJob =
            scope?.launch {
                show(playing.videoId, canvas.find(playing, durationSeconds, keepShown))
                prepareNext()
            }
    }

    fun findBestPart() {
        partJob?.cancel()
        val songId = song?.videoId?.takeIf { isSong } ?: return
        partJob = scope?.launch { bestParts.follow(songId, durationSeconds * 1000L) { positionMs } }
    }

    fun stop() {
        asked = false
        failures = 0
        canvasJob?.cancel()
        partJob?.cancel()
        canvas.clearShown()
        bestParts.clear()
    }

    /** The next two songs, one after the other. */
    private suspend fun prepareNext() {
        for (step in 1..SONGS_AHEAD) {
            delay(WAIT_MS)
            AppOnScreen.onScreen.first { it }
            if (!mayPrepare()) return
            // Read again each time: the queue may have changed while the last loop was made.
            val tracks = player.queueData.value?.data?.listTracks.orEmpty()
            val track = tracks.getOrNull(player.currentOrderIndex() + step) ?: return
            if (track.toGenericMediaItem().isSong()) canvas.prepare(track.toSongEntity(), track.durationSeconds ?: 0)
        }
    }

    private companion object {
        const val SONGS_AHEAD = 2
        const val MAX_FAILURES = 3
        const val WAIT_MS = 8_000L
    }
}
