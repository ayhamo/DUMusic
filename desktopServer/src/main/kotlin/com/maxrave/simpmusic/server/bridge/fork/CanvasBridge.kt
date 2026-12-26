/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.bridge.fork

import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.canvas.CanvasResult
import com.maxrave.domain.extension.isSong
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.fork.canvas.CanvasSettings
import com.maxrave.fork.canvas.CanvasSource
import com.maxrave.fork.canvas.CanvasTools
import com.maxrave.fork.canvas.ShownCanvas
import com.maxrave.fork.canvas.SongChoice
import com.maxrave.fork.canvas.SongPart
import com.maxrave.fork.canvas.VideoHit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How long the playing song is; [durationMs] is not above 0 while that is not known. */
internal data class SongLength(val durationMs: Long, val isLive: Boolean)

/** Looks up the canvas and the best part of whatever plays, as SharedViewModel does for the Compose app. */
internal class CanvasBridge(
    tools: CanvasTools,
    handler: MediaPlayerHandler,
    length: Flow<SongLength>,
    scope: CoroutineScope,
) {
    val settings: CanvasSettings = tools.settings
    private val canvas = tools.canvas
    private val bestParts = tools.bestParts
    private val playing = tools.playing

    private val found = MutableStateFlow<Pair<String, CanvasResult>?>(null)

    /** Something the app shows of the playing song's canvas or best part, or of their settings, is another. */
    val changes: Flow<Any?> =
        merge(found, canvas.shown, bestParts.part, settings.sources, settings.order, settings.bestPart, settings.limitMb, canvas.changes)

    init {
        playing.attach(scope) { songId, picture -> found.value = picture?.takeIf { plays(songId) }?.let { songId to it } }
        scope.launch {
            val asked = mutableSetOf<Int>()
            var songId: String? = null
            combine(handler.nowPlayingState.distinctUntilChangedBy { it.songEntity?.videoId }, length, ::Pair)
                .distinctUntilChanged()
                .collect { (state, length) ->
                    val song = state.songEntity
                    if (song?.videoId != songId) {
                        songId = song?.videoId
                        asked.clear()
                        playing.stop()
                        found.value = null
                    }
                    if (song == null || length.isLive || length.durationMs <= 0) return@collect
                    // The song's own length first: the player's may still change while it starts.
                    val seconds = song.durationSeconds.takeIf { it > 0 } ?: (length.durationMs / 1000).toInt()
                    if (!asked.add(seconds)) return@collect
                    playing.findBestPart()
                    if (state.mediaItem.isSong() && found.value == null) playing.findCanvas(seconds)
                }
        }
    }

    fun canvasOf(songId: String): CanvasResult? = found.value?.takeIf { it.first == songId }?.second

    fun shown(songId: String): ShownCanvas? = canvas.shown.value?.takeIf { it.songId == songId }

    fun part(songId: String): SongPart? = bestParts.part.value?.takeIf { it.songId == songId }

    suspend fun switchSource(songId: String, source: CanvasSource, on: Boolean) = canvas.change(songId) { it.switched(source, on) }

    suspend fun reset(songId: String) = canvas.change(songId) { SongChoice() }

    suspend fun pickPart(songId: String, startMs: Long) {
        shown(songId)?.let { canvas.pickPart(it, startMs) }
    }

    suspend fun reject(songId: String) {
        shown(songId)?.let { canvas.reject(it) }
    }

    /** Null when the song no longer plays. */
    suspend fun videos(songId: String): List<VideoHit>? = song(songId)?.let { canvas.videos(it, playing.durationSeconds) }

    /** False when the video makes no loop, null when the song no longer plays. */
    suspend fun pickVideo(songId: String, videoId: String): Boolean? = song(songId)?.let { canvas.pickVideo(it, playing.durationSeconds, videoId) }

    suspend fun saveBestPart(songId: String, startMs: Long) = bestParts.setOwn(songId, startMs)

    suspend fun forgetBestPart(songId: String) {
        bestParts.forgetOwn(songId)
        withContext(Dispatchers.Main) { if (plays(songId)) playing.findBestPart() }
    }

    suspend fun setLimitMb(megabytes: Int) {
        settings.setLimitMb(megabytes)
        canvas.trimCaches()
    }

    suspend fun loopsSize(): Long = canvas.loopsSize()

    suspend fun clearLoops() = canvas.clearLoops()

    private fun plays(songId: String): Boolean = song(songId) != null

    private fun song(songId: String): SongEntity? = playing.song?.takeIf { it.videoId == songId }
}
