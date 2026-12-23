/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.history

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.simpmusic.fork.spotify.model.YouTubeSong
import kotlin.time.Instant

/** A play as SimpMusic's `PlaybackEventEntity` holds it, with the song its other tables need. */
data class PlaybackEvent(
    /** `PlaybackEventEntity.syncId`, which is unique there. */
    val syncId: String,
    /** Local time, as SimpMusic stores it. */
    val timestamp: LocalDateTime,
    val song: YouTubeSong,
    val durationSecond: Long,
    val listenedSecond: Long,
    /**
     * `PlaybackEventEntity.deviceId`. Not null, so that the plays count in the statistics but stay out of "Recently
     * played" and aren't sent to the user's other devices as this one's own.
     */
    val deviceId: String = DEVICE,
) {
    internal companion object {
        const val DEVICE = "spotify-import"

        /**
         * By SimpMusic's rules (`mayBeTrackingListeningLocal`): a play counts from a fifth of the song on, and from
         * four fifths as the whole song. Null when it doesn't count. A song of unknown length counts after 30 seconds.
         */
        fun of(play: ImportedPlay, song: YouTubeSong, zone: TimeZone): PlaybackEvent? {
            val counts = if (song.durationMs > 0) play.playedMs * 5 >= song.durationMs else play.playedMs >= 30_000
            if (!counts) return null
            val whole = song.durationMs > 0 && play.playedMs * 5 >= song.durationMs * 4
            return PlaybackEvent(
                syncId = play.id,
                timestamp = Instant.fromEpochMilliseconds(play.endedAtMs).toLocalDateTime(zone),
                song = song,
                durationSecond = song.durationMs / 1000,
                listenedSecond = (if (whole) song.durationMs else play.playedMs) / 1000,
            )
        }
    }
}

/** SimpMusic's statistics. */
interface PlaybackHistory {
    /**
     * Writes the plays with their artists, and the song where the app doesn't know it yet, all of them or none. A play
     * already there with the same [PlaybackEvent.syncId] is replaced.
     */
    suspend fun put(events: List<PlaybackEvent>)

    suspend fun remove(syncIds: List<String>)
}
