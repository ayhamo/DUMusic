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
package org.simpmusic.fork.spotifyapp.history

import androidx.room.PooledConnection
import androidx.room.immediateTransaction
import androidx.room.useReaderConnection
import androidx.room.useWriterConnection
import com.maxrave.data.db.MusicDatabase
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.entities.analytics.PlaybackEventEntity
import com.maxrave.domain.utils.toSongEntity
import kotlinx.datetime.LocalDateTime
import org.simpmusic.fork.spotify.history.PlaybackEvent
import org.simpmusic.fork.spotify.history.PlaybackHistory
import org.simpmusic.fork.spotify.model.YouTubeSong
import org.simpmusic.fork.spotifyapp.store.SpotifyDatabase
import org.simpmusic.fork.spotifyapp.store.marks
import org.simpmusic.fork.spotifyapp.store.query
import org.simpmusic.fork.spotifyapp.store.run
import org.simpmusic.fork.spotifyapp.youtube.toTrack

/**
 * SimpMusic's statistics. The plays go straight into its tables: what follows a play in the app (scrobbling, the note
 * for library sync, "most played") hangs on the player and not on the tables, so none of it happens for these.
 */
class Statistics(private val music: MusicDatabase, private val own: SpotifyDatabase) : PlaybackHistory {
    override suspend fun put(events: List<PlaybackEvent>) {
        val sync = music.getSyncDao()
        val firstHeard = events.groupBy { it.song.videoId }.values.map { plays -> plays.minBy { it.timestamp } }
        val added = music.useWriterConnection { connection ->
            connection.immediateTransaction {
                events.chunked(MOST).forEach { some -> delete(some.map { it.syncId }) }
                val added = firstHeard.filter { sync.insertSongIfMissing(it.song.entity(it.timestamp)) != -1L }
                events.forEach { event -> sync.insertEventWithArtists(event.entity(), event.song.artists.mapNotNull { it.channelId }) }
                added
            }
        }
        music.invalidationTracker.refreshAsync()
        if (added.isNotEmpty()) {
            own.change { added.forEach { run("INSERT OR IGNORE INTO added_song (videoId) VALUES (?)", it.song.videoId) } }
        }
    }

    override suspend fun remove(syncIds: List<String>) {
        music.useWriterConnection { connection ->
            connection.immediateTransaction { syncIds.chunked(MOST).forEach { delete(it) } }
        }
        music.invalidationTracker.refreshAsync()
    }

    /** Removes the songs only imports brought and nothing uses: no play, playlist, album, like, download or queue. */
    suspend fun removeUnusedSongs() {
        val songs = own.read { query("SELECT videoId FROM added_song") { it.getText(0) } }
        songs.chunked(MOST).forEach { some ->
            val played = music.useReaderConnection { connection ->
                connection.usePrepared("SELECT DISTINCT videoId FROM playback_event WHERE videoId IN (${marks(some.size)})") { statement ->
                    some.forEachIndexed { index, id -> statement.bindText(index + 1, id) }
                    buildSet { while (statement.step()) add(statement.getText(0)) }
                }
            }
            val unused = some - played
            if (unused.isEmpty()) return@forEach
            music.getDatabaseDao().deleteSongsByIds(unused)
            own.change { run("DELETE FROM added_song WHERE videoId IN (${marks(unused.size)})", *unused.toTypedArray()) }
        }
    }

    private suspend fun PooledConnection.delete(syncIds: List<String>) =
        usePrepared("DELETE FROM playback_event WHERE syncId IN (${marks(syncIds.size)})") { statement ->
            syncIds.forEachIndexed { index, id -> statement.bindText(index + 1, id) }
            statement.step()
        }

    private fun PlaybackEvent.entity() = PlaybackEventEntity(
        timestamp = timestamp,
        videoId = song.videoId,
        albumBrowseId = song.albumId,
        durationSecond = durationSecond,
        listenedSecond = listenedSecond,
        syncId = syncId,
        deviceId = deviceId,
    )

    /** Dated back to when it was heard: with today's date it would fill "Recently added". */
    private fun YouTubeSong.entity(heard: LocalDateTime): SongEntity =
        toTrack().toSongEntity().copy(inLibrary = heard, favoriteAt = null, downloadedAt = null)

    private companion object {
        const val MOST = 500
    }
}
