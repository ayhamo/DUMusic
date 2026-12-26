/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.mediaservice.handler.ControlState
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.handler.PlayerEvent
import com.maxrave.domain.mediaservice.handler.RepeatState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class QueueTransitionsTest {
    private val pair = SongPair("a", "b")
    private val control = MutableStateFlow(ControlState(isPlaying = true, isShuffle = false, repeatState = RepeatState.None, isLiked = false, isNextAvailable = true, isPreviousAvailable = true, isCrossfading = false, volume = 1f))
    private val transitions = QueueTransitions(player())
    private var onPlayer: (() -> Unit) -> Unit = { it() }

    @AfterTest
    fun away() {
        TransitionStudio.instance = null
    }

    @Test
    fun `playback waits for the preview and goes on however it ends`() =
        runBlocking {
            val playing = mutableListOf<Boolean>()
            TransitionStudio.instance = studio { playing += control.value.isPlaying; true }
            assertEquals(true, transitions.preview(pair) {})
            TransitionStudio.instance = studio { error("no room") }
            assertEquals(false, transitions.preview(pair) {})
            assertEquals(listOf(false), playing)
            assertEquals(true, control.value.isPlaying)

            val started = CompletableDeferred<Unit>()
            TransitionStudio.instance = studio { started.complete(Unit); awaitCancellation() }
            val job = launch { transitions.preview(pair) {} }
            started.await()
            assertEquals(false, control.value.isPlaying)
            job.cancelAndJoin()
            assertEquals(true, control.value.isPlaying)
        }

    @Test
    fun `playback waits for a second preview too, though the player takes its time`() =
        runBlocking {
            onPlayer = { change -> launch { delay(50); change() } }
            val started = CompletableDeferred<Unit>()
            TransitionStudio.instance = studio { started.complete(Unit); awaitCancellation() }
            val first = launch { transitions.preview(pair) {} }
            started.await()
            first.cancel()

            var playing: Boolean? = null
            TransitionStudio.instance = studio { delay(100); playing = control.value.isPlaying; true }
            transitions.preview(pair) {}
            assertEquals(false, playing)
            assertEquals(true, control.value.isPlaying)
        }

    @Test
    fun `paused playback stays paused`() =
        runBlocking {
            control.value = control.value.copy(isPlaying = false)
            TransitionStudio.instance = studio { true }
            transitions.preview(pair) {}
            assertEquals(false, control.value.isPlaying)
        }

    private fun studio(play: suspend () -> Boolean) =
        object : TransitionStudio {
            override val changes = MutableStateFlow(0)

            override suspend fun look(pair: SongPair, positionSec: Double) = null

            override suspend fun change(pair: SongPair, change: TransitionChange) = Unit

            override suspend fun move(pair: SongPair, positionSec: Double, outgoing: Boolean, bySec: Double, exact: Boolean) = true

            override suspend fun preview(pair: SongPair, at: (Double) -> Unit) = play()
        }

    private fun player() =
        Proxy.newProxyInstance(MediaPlayerHandler::class.java.classLoader, arrayOf(MediaPlayerHandler::class.java)) { _, method, args ->
            when (method.name) {
                "getControlState" -> control
                "getQueueData", "getNowPlaying" -> MutableStateFlow(null)
                "onPlayerEvent" -> check(args[0] == PlayerEvent.PlayPause).also { onPlayer { control.value = control.value.copy(isPlaying = !control.value.isPlaying) } }
                else -> error("${method.name} was called")
            }
        } as MediaPlayerHandler
}
