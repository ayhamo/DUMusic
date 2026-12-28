/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.data.entities.LyricsEntity
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.metadata.Lyrics
import com.maxrave.domain.utils.toLyricsEntity
import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

/**
 * Saves the lyrics of the song that plays next while the one before it still plays: a mix is planned by where a song is
 * sung, and the player saves lyrics only once their song plays, so the same two songs were mixed otherwise the next time.
 */
internal class UpcomingLyrics(
    private val saved: suspend (videoId: String) -> LyricsEntity?,
    private val song: suspend (videoId: String) -> SongEntity?,
    /** The song's seconds as the queue has them. Without a length another version's lyrics would do, so none are looked for. */
    private val length: suspend (videoId: String) -> Int?,
    private val find: suspend (SongEntity) -> Lyrics?,
    private val save: suspend (LyricsEntity) -> Unit,
    private val scope: CoroutineScope,
    private val again: Duration = 5.minutes,
) {
    private val lock = Mutex()
    private val asked = LinkedHashMap<String, Job>()
    private val missedAt = HashMap<String, TimeSource.Monotonic.ValueTimeMark>()

    /** Returns when [videoId]'s lyrics are saved or none were found. A song is looked for once, and again some minutes after a try that found none; who stops waiting stops nobody else. */
    suspend fun fetch(
        videoId: String,
        title: String,
        artist: String,
    ) {
        lock
            .withLock {
                asked[videoId]?.takeUnless { missedAt[videoId]?.let { at -> at.elapsedNow() > again } == true } ?: scope.launch { look(videoId, title, artist) }.also {
                    asked[videoId] = it
                    missedAt.remove(videoId)
                    if (asked.size > KEPT) asked.keys.first().let { old ->
                        asked.remove(old)
                        missedAt.remove(old)
                    }
                }
            }.join()
    }

    private suspend fun look(
        videoId: String,
        title: String,
        artist: String,
    ) {
        try {
            if (saved(videoId) != null) return
            val known = song(videoId) ?: unsaved(videoId, title, artist)
            val seconds = known.durationSeconds.takeIf { it > 0 } ?: length(videoId)?.takeIf { it > 0 }
            val found = seconds?.let { find(known.copy(durationSeconds = it)) }
            if (found == null) {
                Logger.i(TAG, "none found for $videoId")
                missed(videoId)
            } else if (saved(videoId) == null) { // played meanwhile: what the player saved stays
                save(found.toLyricsEntity(videoId))
                Logger.i(TAG, "saved ahead for $videoId: ${found.syncType}")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "not found for $videoId: ${e.message}")
            missed(videoId)
        }
    }

    private suspend fun missed(videoId: String) = lock.withLock { missedAt[videoId] = TimeSource.Monotonic.markNow() }

    /** For a song the app's database doesn't have yet. The player joins its artists with commas. */
    private fun unsaved(
        videoId: String,
        title: String,
        artist: String,
    ) = SongEntity(
        videoId = videoId,
        artistName = listOf(artist.substringBefore(", ")),
        duration = "",
        durationSeconds = 0,
        isAvailable = true,
        isExplicit = false,
        likeStatus = "",
        title = title,
        videoType = "",
        category = null,
        resultType = null,
    )

    private companion object {
        const val TAG = "UpcomingLyrics"
        const val KEPT = 200
    }
}
