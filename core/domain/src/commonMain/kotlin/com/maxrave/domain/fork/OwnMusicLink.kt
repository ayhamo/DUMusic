/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.data.model.browse.album.Track

/**
 * What the app asks the servers of the user's own music, by a song's `own:` id. `fork-ownmusic` answers;
 * there is none on iOS. Nothing here throws, and nothing uses the network before a source was added.
 */
interface OwnMusicLink {
    /** Sends what the last run couldn't. Once is enough; more does no harm. */
    fun start()

    /** Whether the server has a heart on [song], or will have; null when it can't say, and then nothing changes. */
    suspend fun heart(song: String): Boolean?

    /** Kept until the server has it, also over a restart. */
    suspend fun setHeart(
        song: String,
        liked: Boolean,
    )

    /** [song] has started to play. */
    fun playing(song: String)

    /** [song] was really heard. Kept until the server has it, and counted there once. */
    fun heard(
        song: String,
        startedAtMs: Long,
    )

    /** What the server or the file has, or null. */
    suspend fun lyrics(song: String): OwnLyrics?

    /** Instant Mix: [song], then songs of its source that go with it. Null when there are none. */
    suspend fun startRadio(song: String): OwnRadioPart?

    /** What Endless queue plays after [song]: songs that go with it, else others from the same source. */
    suspend fun playOn(song: String): OwnRadioPart?

    /** The next part of the radio of [song], from where the last one ended: its [OwnRadioPart.next]. */
    suspend fun moreRadio(
        song: String,
        next: String,
    ): OwnRadioPart?
}

/** Times are in the song's own time. [synced]: whether the lines have times. */
class OwnLyrics(
    val lines: List<OwnLyricsLine>,
    val synced: Boolean,
)

/** [words], when there are any, give [text] together. [singer]: who sings it, as the file names them ("v1"). */
class OwnLyricsLine(
    val startMs: Long?,
    val endMs: Long?,
    val text: String,
    val words: List<Pair<Long, String>> = emptyList(),
    val singer: String? = null,
)

class OwnRadioPart(
    val tracks: List<Track>,
    val next: String?,
)
