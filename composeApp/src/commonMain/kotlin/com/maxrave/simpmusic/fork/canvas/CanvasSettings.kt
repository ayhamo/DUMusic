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
package com.maxrave.simpmusic.fork.canvas

import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.manager.DataStoreManager.Values.TRUE
import com.maxrave.domain.manager.DataStoreManager.Values.FALSE
import com.maxrave.fork.canvas.CanvasSource
import com.maxrave.fork.canvas.Misses
import com.maxrave.fork.canvas.SavedLines
import com.maxrave.fork.canvas.SongChoice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Everything the canvas and the best part keep in settings. Both ask YouTube, so both start off. */
class CanvasSettings(
    private val store: DataStoreManager,
) {
    private val lock = Mutex()

    val musicVideo: Flow<Boolean> = switch(MUSIC_VIDEO)
    val bestPart: Flow<Boolean> = switch(BEST_PART)
    val order: Flow<List<CanvasSource>> = store.getString(ORDER).distinctUntilChanged().map { CanvasSource.parseOrder(it) }
    val limitMb: Flow<Int> = store.getString(LIMIT).distinctUntilChanged().map { it?.toIntOrNull() ?: DEFAULT_LIMIT_MB }

    suspend fun setMusicVideo(on: Boolean) = store.putString(MUSIC_VIDEO, if (on) TRUE else FALSE)

    suspend fun setBestPart(on: Boolean) = store.putString(BEST_PART, if (on) TRUE else FALSE)

    suspend fun setOrder(order: List<CanvasSource>) = store.putString(ORDER, CanvasSource.storeOrder(order))

    suspend fun setLimitMb(megabytes: Int) = store.putString(LIMIT, megabytes.toString())

    /** The sources that are on. Apple and Spotify follow SimpMusic's own switches. */
    val sources: Flow<Set<CanvasSource>> =
        combine(musicVideo, store.amAnimatedArtwork, store.spotifyCanvas) { video, apple, spotify ->
            buildSet {
                if (video) add(CanvasSource.MUSIC_VIDEO)
                if (apple == TRUE) add(CanvasSource.APPLE)
                if (spotify == TRUE) add(CanvasSource.SPOTIFY)
            }
        }.distinctUntilChanged()

    suspend fun sourcesOn(): Set<CanvasSource> = sources.first()

    suspend fun choice(songId: String): SongChoice = SongChoice.parse(line(CHOICES, songId))

    suspend fun setChoice(
        songId: String,
        choice: SongChoice,
    ) = setLine(CHOICES, songId, choice.line().takeUnless { choice.isDefault })

    /** The part the listener set for this song. */
    suspend fun ownPartMs(songId: String): Long? = line(PARTS, songId)?.toLongOrNull()

    suspend fun setOwnPartMs(
        songId: String,
        startMs: Long?,
    ) = setLine(PARTS, songId, startMs?.toString())

    suspend fun misses(): Misses = Misses().apply { load(store.getString(MISSES).first()) }

    suspend fun changeMisses(change: Misses.() -> Unit) =
        lock.withLock {
            store.putString(MISSES, misses().apply(change).text())
        }

    private fun switch(key: String) = store.getString(key).map { it == TRUE }.distinctUntilChanged()

    private suspend fun lines(key: String) = SavedLines(SONGS_KEPT).apply { load(store.getString(key).first()) }

    private suspend fun line(
        key: String,
        songId: String,
    ): String? = lines(key)[songId]

    private suspend fun setLine(
        key: String,
        songId: String,
        value: String?,
    ) = lock.withLock {
        store.putString(key, lines(key).also { it[songId] = value }.text())
    }

    companion object {
        val LIMITS_MB = listOf(100, 250, 500, 1000)
        private const val DEFAULT_LIMIT_MB = 250
        private const val SONGS_KEPT = 2000
        private const val MUSIC_VIDEO = "fork_canvas_video"
        private const val BEST_PART = "fork_best_part"
        private const val ORDER = "fork_canvas_order"
        private const val LIMIT = "fork_canvas_limit_mb"
        private const val CHOICES = "fork_canvas_choices"
        private const val PARTS = "fork_best_parts"
        private const val MISSES = "fork_canvas_misses"
    }
}
