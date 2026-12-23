/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.mediaservice

import com.maxrave.domain.data.model.playback.TrackPosition
import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.mediaservice.player.MediaPlayerInterface
import com.maxrave.domain.repository.PlaybackPositionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals

/** A long track goes back to its own last position, except when a saved queue starts it at another one. */
class LongTrackResumeTest {
    private var playing = "mix"
    private val sought = mutableListOf<Long>()
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val resume = LongTrackResume(player(), SavedPositions)

    @Test
    fun `a long track goes back to where it stopped`() {
        start("mix")
        assertEquals(listOf(900_000L), sought)
    }

    @Test
    fun `a saved queue's track stays at the queue's position`() {
        resume.leaveNext("mix")
        start("mix")
        assertEquals(emptyList(), sought)
    }

    @Test
    fun `only that one start is left alone`() {
        resume.leaveNext("mix")
        start("mix")
        start("other")
        start("mix")
        assertEquals(listOf(900_000L), sought)
    }

    @Test
    fun `a track already playing no longer goes back`() {
        resume.onTrackStarted("mix", scope)
        resume.leaveNext("mix")
        resume.onTick()
        assertEquals(emptyList(), sought)
    }

    private fun start(videoId: String) {
        playing = videoId
        resume.onTrackStarted(videoId, scope)
        resume.onTick()
    }

    /** Only what LongTrackResume asks of a player. */
    private fun player(): MediaPlayerInterface =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(MediaPlayerInterface::class.java)) { _, method, args ->
            when (method.name) {
                "getCrossfadeSuppressed" -> false
                "getDuration" -> 3_600_000L
                "isPlaying" -> true
                "getCurrentMediaItem" -> GenericMediaItem.EMPTY.copy(mediaId = playing)
                "seekTo" -> {
                    sought += args[0] as Long
                    null
                }
                else -> error("not expected: ${method.name}")
            }
        } as MediaPlayerInterface

    private object SavedPositions : PlaybackPositionRepository {
        override val positions: Flow<Map<String, TrackPosition>> = flowOf(mapOf("mix" to TrackPosition(900_000, 3_600_000)))

        override suspend fun save(
            videoId: String,
            positionMs: Long,
            durationMs: Long,
            isPodcast: Boolean,
        ) = Unit

        override suspend fun setSavingPaused(paused: Boolean) = Unit
    }
}
