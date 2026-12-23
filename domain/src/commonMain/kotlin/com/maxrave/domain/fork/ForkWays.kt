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
package com.maxrave.domain.fork

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock

/**
 * Which ways of getting a stream have failed a song, so a retry asks another one.
 *
 * A way is one client of our resolver or one of SimpMusic's extractors. One whose link failed while
 * playing is left out for that song for ten minutes.
 */
class ForkWayMemory(
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private data class Song(
        val serving: Set<String> = emptySet(),
        val benchedUntil: Map<String, Long> = emptyMap(),
    )

    private val songs = MutableStateFlow<Map<String, Song>>(emptyMap())

    /** [way] gave [videoId] the link it plays from (a video has two: sound and picture). */
    fun served(
        videoId: String,
        way: String,
    ) = change(videoId) { it.copy(serving = it.serving + way) }

    /** The link [videoId] was playing from failed: whatever served it is left out. */
    fun failed(videoId: String) {
        val until = nowMs() + BENCH_MS
        change(videoId) { song -> Song(benchedUntil = song.benchedUntil + song.serving.associateWith { until }) }
    }

    fun benched(videoId: String): Set<String> {
        val now = nowMs()
        return songs.value[videoId]
            ?.benchedUntil
            .orEmpty()
            .filterValues { it > now }
            .keys
    }

    /** Every way has failed: the next play starts over instead of finding them all left out. */
    fun forget(videoId: String) = songs.update { it - videoId }

    /** Runs [ask] unless [way] is left out for [videoId], and remembers it when it answers. */
    inline fun <T : Any> tryWay(
        videoId: String,
        way: String,
        ask: () -> T?,
    ): T? = if (way in benched(videoId)) null else ask()?.also { served(videoId, way) }

    private fun change(
        videoId: String,
        edit: (Song) -> Song,
    ) = songs.update { all ->
        // Re-added last, so the oldest song is the one dropped.
        val rest = (all - videoId).let { if (it.size >= MAX_SONGS) it - it.keys.first() else it }
        rest + (videoId to edit(all[videoId] ?: Song()))
    }

    private companion object {
        const val BENCH_MS = 10 * 60_000L
        const val MAX_SONGS = 200
    }
}

val ForkWays = ForkWayMemory()
