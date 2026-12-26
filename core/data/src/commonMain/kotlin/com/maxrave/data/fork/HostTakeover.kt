/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.data.model.listentogether.ListenTogetherRoom
import com.maxrave.domain.data.player.PlayerConstants
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.simpmusic.listentogether.RoomCommands
import kotlin.coroutines.CoroutineContext

private const val TAG = "HostTakeover"

/** The player has no flow for being ready. */
private const val POLL_MS = 50L

/**
 * How long somebody just made host keeps quiet: until the room's song is ready here, or, if it
 * can't be loaded or the room has none, until they play something themselves. The second half is
 * what keeps a song that never loads from silencing the host for good.
 *
 * The idea is from Metrolist (GPL-3.0), commit 291be8954; the code is ours.
 */
internal class HostTakeover(
    private val handler: MediaPlayerHandler,
    private val session: RoomCommands,
    private val main: CoroutineContext,
    private val loadTimeoutMs: Long,
) {
    suspend fun awaitSong(
        room: ListenTogetherRoom,
        load: suspend () -> Unit,
    ) {
        val before = handler.nowPlaying.value?.mediaId
        val roomSong = room.currentTrack?.id?.ifBlank { null }
        if (roomSong != null && isLoaded(roomSong, room.isPlaying, load)) return
        Logger.i(TAG, "No room song to take over ($roomSong), waiting for the host to play something")
        // The song from before counts only once it was started again.
        val old = before.takeIf { it != roomSong && it == handler.nowPlaying.value?.mediaId }
        var stopped = false
        combine(handler.nowPlaying, handler.controlState) { item, control -> item?.mediaId to control.isPlaying }
            .first { (song, playing) ->
                if (!playing) stopped = true
                playing && song != null && (song != old || stopped)
            }
    }

    private suspend fun isLoaded(
        song: String,
        playing: Boolean,
        load: suspend () -> Unit,
    ): Boolean =
        try {
            load()
            withTimeoutOrNull(loadTimeoutMs) {
                handler.nowPlaying.first { it?.mediaId == song }
                // After a drop the clock needs a moment, and a playing song's position needs the clock.
                while (!isReady() || (playing && !session.clockKnown)) delay(POLL_MS)
            } != null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e(TAG, "Loading the room's song failed: ${e.message}")
            false
        }

    private suspend fun isReady() = withContext(main) { handler.player.playbackState == PlayerConstants.STATE_READY }
}
