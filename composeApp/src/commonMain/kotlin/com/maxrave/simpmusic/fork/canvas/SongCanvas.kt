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

import com.maxrave.common.Config
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.canvas.CanvasResult
import com.maxrave.domain.data.player.AppOnScreen
import com.maxrave.domain.fork.NO_CANVAS
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.CacheRepository
import com.maxrave.domain.repository.LyricsCanvasRepository
import com.maxrave.domain.utils.Resource
import com.maxrave.fork.canvas.CanvasSource
import com.maxrave.fork.canvas.LoopSong
import com.maxrave.fork.canvas.SongChoice
import com.maxrave.fork.canvas.VideoHit
import com.maxrave.fork.canvas.VideoLoop
import com.maxrave.fork.canvas.VideoLoops
import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** What a song shows now, and where it came from. */
data class ShownCanvas(
    val songId: String,
    val source: CanvasSource,
    val picture: CanvasResult,
    val loop: VideoLoop? = null,
)

/** Finds a song's canvas: the sources that are on, in the listener's order, with the choices made for that song. */
@OptIn(ExperimentalTime::class)
class SongCanvas(
    val settings: CanvasSettings,
    private val store: DataStoreManager,
    private val repository: LyricsCanvasRepository,
    private val cache: CacheRepository,
    private val chorus: Chorus,
    /** Null where loops can't be made (iOS). */
    private val loops: VideoLoops?,
) {
    private val _shown = MutableStateFlow<ShownCanvas?>(null)
    val shown: StateFlow<ShownCanvas?> = _shown.asStateFlow()

    private val _changes = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** Songs whose choice just changed; the player asks [find] again for them. */
    val changes: Flow<String> = _changes

    val makesLoops: Boolean get() = loops != null

    fun clearShown() {
        _shown.value = null
    }

    /** The song's canvas, or null. Remembers what it answered in [shown]. */
    suspend fun find(
        song: SongEntity,
        durationSeconds: Int,
    ): CanvasResult? {
        val songId = song.videoId
        _shown.value = null
        val on = settings.sourcesOn()
        val choice = settings.choice(songId)
        val failed = mutableSetOf<CanvasSource>()
        for (source in choice.order(settings.order.first()).filter { it in on }) {
            val key = missKey(source, songId, choice)
            if (settings.misses().has(key, now())) continue
            val found =
                try {
                    ask(source, song, durationSeconds, choice)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logger.w(TAG, "${source.id} could not be asked: ${e.message}")
                    failed += source
                    continue
                }
            if (found == null) {
                settings.changeMisses { add(key, now()) }
                continue
            }
            _shown.value = found
            trimCaches()
            return found.picture
        }
        return savedPicture(song, failed)?.also { _shown.value = it }?.picture
    }

    /** Makes the loop of a song that comes up soon, when its music video would be asked first. */
    suspend fun prepare(
        song: SongEntity,
        durationSeconds: Int,
    ) {
        val maker = loops ?: return
        val on = settings.sourcesOn()
        val choice = settings.choice(song.videoId)
        if (choice.order(settings.order.first()).firstOrNull { it in on } != CanvasSource.MUSIC_VIDEO) return
        val key = missKey(CanvasSource.MUSIC_VIDEO, song.videoId, choice)
        if (settings.misses().has(key, now()) || maker.saved(song.videoId, choice) != null) return
        try {
            if (maker.find(loopSong(song, durationSeconds), choice) == null) settings.changeMisses { add(key, now()) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "no loop prepared: ${e.message}")
        }
    }

    suspend fun videos(
        song: SongEntity,
        durationSeconds: Int,
    ): List<VideoHit> = loops?.videos(loopSong(song, durationSeconds), settings.choice(song.videoId).rejected).orEmpty()

    /** Keeps [videoId] for the song, once it is known to make a loop. False when it doesn't. */
    suspend fun pickVideo(
        song: SongEntity,
        durationSeconds: Int,
        videoId: String,
    ): Boolean {
        val choice = settings.choice(song.videoId).withVideo(videoId)
        loops?.find(loopSong(song, durationSeconds), choice, onlyPicked = true) ?: return false
        change(song.videoId) { choice }
        return true
    }

    suspend fun pickPart(
        shown: ShownCanvas,
        startMs: Long,
    ) {
        val loop = shown.loop ?: return
        change(shown.songId) { it.withPart(loop.videoId, startMs) }
    }

    suspend fun reject(shown: ShownCanvas) {
        val loop = shown.loop ?: return
        loops?.forget(shown.songId, loop.videoId)
        change(shown.songId) { it.without(loop.videoId) }
    }

    /** Saves the song's new choice and has its canvas looked up again. */
    suspend fun change(
        songId: String,
        change: (SongChoice) -> SongChoice,
    ) {
        val choice = change(settings.choice(songId))
        settings.setChoice(songId, choice)
        settings.changeMisses { CanvasSource.entries.forEach { forget(missKey(it, songId, choice)) } }
        _changes.emit(songId)
    }

    suspend fun loopsSize(): Long = loops?.size() ?: 0

    suspend fun clearLoops() {
        loops?.trim(0, keep = shownLoop)
    }

    suspend fun trimCaches() {
        val limit = settings.limitMb.first() * 1024L * 1024
        loops?.trim(limit, keep = shownLoop)
        // SimpMusic's own canvas cache has no limit of its own, so it is left alone unless our loops are used.
        if (CanvasSource.MUSIC_VIDEO in settings.sourcesOn()) cache.trimCache(Config.CANVAS_CACHE, limit)
    }

    private val shownLoop: String? get() = _shown.value?.loop?.path

    /** Null: the source has nothing for this song. Throws when it could not be asked. */
    private suspend fun ask(
        source: CanvasSource,
        song: SongEntity,
        durationSeconds: Int,
        choice: SongChoice,
    ): ShownCanvas? {
        val songId = song.videoId
        if (source == CanvasSource.MUSIC_VIDEO) {
            val maker = loops ?: return null
            val loop = maker.saved(songId, choice) ?: run {
                AppOnScreen.onScreen.first { it } // nobody sees it before that, and making one costs data and time
                maker.find(loopSong(song, durationSeconds), choice)
            } ?: return null
            return ShownCanvas(songId, source, CanvasResult(isVideo = true, canvasUrl = loop.path, canvasThumbUrl = null), loop)
        }
        val answer =
            when (source) {
                CanvasSource.APPLE -> repository.getAMAnimatedArtwork(songId)
                else -> repository.getCanvas(store, songId, durationSeconds)
            }.first { it is Resource.Success || it is Resource.Error }
        val picture = answer.data.takeIf { answer is Resource.Success }
        if (picture == null) {
            if (answer.message == NO_CANVAS) return null
            error(answer.message ?: "no answer")
        }
        if (picture.isVideo) repository.updateCanvasUrl(songId, picture.canvasUrl)
        picture.canvasThumbUrl?.let { repository.updateCanvasThumbUrl(songId, it) }
        return ShownCanvas(songId, source, picture)
    }

    /** The picture saved with the song, for when its source could not be reached (offline). */
    private fun savedPicture(
        song: SongEntity,
        failed: Set<CanvasSource>,
    ): ShownCanvas? {
        val url = song.canvasUrl ?: return null
        val source = if (".m3u8" in url) CanvasSource.APPLE else CanvasSource.SPOTIFY
        if (source !in failed) return null
        val isVideo = ".mp4" in url || ".m3u8" in url
        return ShownCanvas(song.videoId, source, CanvasResult(isVideo, url, song.canvasThumbUrl))
    }

    private suspend fun loopSong(
        song: SongEntity,
        durationSeconds: Int,
    ): LoopSong {
        val durationMs = durationSeconds * 1000L
        return LoopSong(
            id = song.videoId,
            title = song.title,
            artist = song.artistName?.joinToString(", ").orEmpty(),
            durationMs = durationMs,
            chorusMs = chorus.startMs(song.videoId, durationMs),
        )
    }

    /** Another video or part is another question, so its miss has a name of its own. */
    private fun missKey(
        source: CanvasSource,
        songId: String,
        choice: SongChoice,
    ) = if (source == CanvasSource.MUSIC_VIDEO) "${source.id}:$songId:${choice.loopKey}" else "${source.id}:$songId"

    private fun now() = Clock.System.now().toEpochMilliseconds()

    private companion object {
        const val TAG = "SongCanvas"
    }
}
