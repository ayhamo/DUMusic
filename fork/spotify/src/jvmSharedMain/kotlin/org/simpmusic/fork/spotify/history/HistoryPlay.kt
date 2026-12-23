/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.history

import kotlinx.serialization.json.JsonObject
import org.simpmusic.fork.spotify.http.long
import org.simpmusic.fork.spotify.http.text
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** One row of a history download. Both kinds give the time a play ended, in UTC. */
internal class HistoryPlay(
    val title: String,
    /** The song's artist in the account data, the album's in the extended history. */
    val artist: String,
    val album: String?,
    val uri: String?,
    val endedAtMs: Long,
    val playedMs: Long,
    val kind: HistoryKind,
    /** It ran to its end, so [playedMs] is about the song's length. */
    val full: Boolean,
) {
    companion object {
        private val Minute = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

        /** Null for podcasts, audiobooks, songs Spotify has no name for, and damaged rows. */
        fun read(row: JsonObject, kind: HistoryKind): HistoryPlay? = if (kind == HistoryKind.Extended) extended(row) else account(row)

        private fun extended(row: JsonObject): HistoryPlay? = HistoryPlay(
            title = row.text("master_metadata_track_name") ?: return null,
            artist = row.text("master_metadata_album_artist_name") ?: return null,
            album = row.text("master_metadata_album_album_name"),
            uri = row.text("spotify_track_uri"),
            endedAtMs = row.text("ts")?.let { time { Instant.parse(it) } } ?: return null,
            playedMs = row.long("ms_played") ?: return null,
            kind = HistoryKind.Extended,
            full = row.text("reason_end") == "trackdone",
        )

        private fun account(row: JsonObject): HistoryPlay? {
            val title = row.text("trackName") ?: return null
            val artist = row.text("artistName") ?: return null
            if (title == "Unknown Track" && artist == "Unknown Artist") return null
            return HistoryPlay(
                title = title,
                artist = artist,
                album = null,
                uri = null,
                endedAtMs = row.text("endTime")?.let { time { LocalDateTime.parse(it.take(16), Minute).toInstant(ZoneOffset.UTC) } } ?: return null,
                playedMs = row.long("msPlayed") ?: return null,
                kind = HistoryKind.Account,
                full = false,
            )
        }

        private fun time(parse: () -> Instant): Long? = runCatching { parse().toEpochMilli() }.getOrNull()
    }
}
