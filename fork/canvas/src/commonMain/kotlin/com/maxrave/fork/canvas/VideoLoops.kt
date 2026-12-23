/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

/** The song a loop is looked for. [durationMs] 0: not known. [chorusMs]: the chorus from its synced lyrics. */
data class LoopSong(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val chorusMs: Long? = null,
)

/** A saved loop: its file, the video and part it was cut from, and that video's other good parts. */
data class VideoLoop(
    val path: String,
    val videoId: String,
    val startMs: Long,
    val others: List<Long>,
)

/** A search result to pick a loop from. */
data class VideoHit(
    val id: String,
    val title: String,
    val channel: String,
    val lengthSec: Long,
    /** YouTube Music's own word for it, `MUSIC_VIDEO_TYPE_OMV` for the official video. */
    val type: String? = null,
)

/** Finds loops in music videos and keeps them on disk. Everything that asks YouTube throws when a request fails. */
interface VideoLoops {
    /** The loop already on disk for this choice. */
    suspend fun saved(
        songId: String,
        choice: SongChoice,
    ): VideoLoop?

    /** Finds and cuts a loop. Null: the song has no usable video. */
    suspend fun find(
        song: LoopSong,
        choice: SongChoice,
        onlyPicked: Boolean = false,
    ): VideoLoop?

    suspend fun videos(
        song: LoopSong,
        rejected: Set<String>,
    ): List<VideoHit>

    /** Where the part people replay most begins in this very video, or null when nothing stands out. */
    suspend fun mostReplayedMs(
        videoId: String,
        durationMs: Long,
    ): Long?

    /** Deletes the song's loops cut from [videoId]. */
    suspend fun forget(
        songId: String,
        videoId: String,
    )

    suspend fun size(): Long

    /** Deletes the oldest loops until at most [maxBytes] are left. The one at the path [keep] stays: it is on screen. */
    suspend fun trim(
        maxBytes: Long,
        keep: String? = null,
    )
}
