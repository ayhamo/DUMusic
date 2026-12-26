/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlin.concurrent.Volatile

/** Where the playing song's best part begins. [own]: the listener set it. [knownAtMs]: how far the song was when it was found. */
data class SongPart(
    val songId: String,
    val startMs: Long,
    val own: Boolean,
    val knownAtMs: Long,
)

/** Finds the playing song's best part: the listener's own, else what people replay most, else the chorus. */
class BestParts(
    private val settings: CanvasSettings,
    private val chorus: Chorus,
    private val loops: VideoLoops?,
) {
    private val _part = MutableStateFlow<SongPart?>(null)
    val part: StateFlow<SongPart?> = _part.asStateFlow()

    /** The song playing: only its part is shown. */
    @Volatile
    private var followed: String? = null

    fun clear() {
        followed = null
        _part.value = null
    }

    /** Runs until cancelled: lyrics that arrive later may name the chorus. */
    suspend fun follow(
        songId: String,
        durationMs: Long,
        positionMs: () -> Long,
    ) {
        followed = songId
        _part.value = null
        if (!settings.bestPart.first()) return
        settings.ownPartMs(songId)?.let {
            _part.value = SongPart(songId, it, own = true, knownAtMs = positionMs())
            return
        }
        val replayed = mostReplayedMs(songId, durationMs)
        chorus.lines(songId).collect { lines ->
            if (_part.value?.own == true) return@collect
            val start = BestPart.find(replayed, lines, durationMs)
            if (start != _part.value?.startMs) {
                _part.value = start?.let { SongPart(songId, it, own = false, knownAtMs = positionMs()) }
            }
        }
    }

    suspend fun setOwn(
        songId: String,
        startMs: Long,
    ) {
        settings.setOwnPartMs(songId, startMs)
        if (songId == followed) _part.value = SongPart(songId, startMs, own = true, knownAtMs = 0)
    }

    /** Back to the part that is found; [follow] has to run again for it. */
    suspend fun forgetOwn(songId: String) = settings.setOwnPartMs(songId, null)

    private suspend fun mostReplayedMs(
        songId: String,
        durationMs: Long,
    ): Long? =
        try {
            loops?.mostReplayedMs(songId, durationMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w("BestParts", "most replayed part not read: ${e.message}")
            null
        }
}
