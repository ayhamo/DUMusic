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

import com.maxrave.fork.canvas.BestPart
import com.maxrave.fork.canvas.VideoLoops
import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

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

    fun clear() {
        _part.value = null
    }

    /** Runs until cancelled: lyrics that arrive later may name the chorus. */
    suspend fun follow(
        songId: String,
        durationMs: Long,
        positionMs: () -> Long,
    ) {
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
        _part.value = SongPart(songId, startMs, own = true, knownAtMs = 0)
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
