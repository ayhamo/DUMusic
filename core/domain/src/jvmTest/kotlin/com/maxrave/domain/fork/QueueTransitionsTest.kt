/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.mediaservice.handler.ControlState
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.handler.PlayerEvent
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.domain.mediaservice.handler.RepeatState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QueueTransitionsTest {
    private val pair = SongPair("a", "b")
    private val control = MutableStateFlow(ControlState(isPlaying = true, isShuffle = false, repeatState = RepeatState.None, isLiked = false, isNextAvailable = true, isPreviousAvailable = true, isCrossfading = false, volume = 1f))
    private val songs = listOf("a", "b", "c", "d").map(::track)
    private val queue = MutableStateFlow<QueueData?>(QueueData(data = QueueData.Data(listTracks = songs)))
    private val playing = MutableStateFlow<GenericMediaItem?>(null)
    private val transitions = QueueTransitions(player())
    private val wentTo = ArrayList<Float>()
    private var onPlayer: (() -> Unit) -> Unit = { it() }

    @AfterTest
    fun away() {
        TransitionStudio.instance = null
        MixWindow.begins()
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
    fun `the preview ends when the player goes on meanwhile`() =
        runBlocking {
            val started = CompletableDeferred<Unit>()
            var over = false
            TransitionStudio.instance = studio { started.complete(Unit); try { awaitCancellation() } finally { over = true } }
            val previewing = async { transitions.preview(pair) {} }
            started.await()
            delay(SEEN_MS)
            control.value = control.value.copy(isPlaying = true) // the user pressed play
            assertEquals(true, withTimeout(5_000) { previewing.await() }, "it didn't fail")
            assertEquals(true, over)
            assertEquals(true, control.value.isPlaying)
        }

    @Test
    fun `a preview that fails while it plays says so, and playback goes on`() =
        runBlocking {
            var playing: Boolean? = null
            TransitionStudio.instance = studio { playing = control.value.isPlaying; delay(SEEN_MS); throw IOException("the preview stopped") }
            assertEquals(false, transitions.preview(pair) {})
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

    private fun follows(block: suspend CoroutineScope.() -> Unit) =
        runBlocking {
            play("a")
            val job = launch { transitions.follow() }
            delay(SEEN_MS)
            block()
            job.cancelAndJoin()
        }

    private suspend fun play(id: String) {
        playing.value = GenericMediaItem.EMPTY.copy(mediaId = id)
        delay(SEEN_MS)
    }

    private suspend fun mix(on: Boolean) {
        control.value = control.value.copy(isCrossfading = on)
        delay(SEEN_MS)
    }

    private fun shown(steps: Int) = transitions.place(steps)?.let { listOf(it.from.videoId, it.to?.videoId, it.heard) }

    @Test
    fun `the pair that is heard stays until its mix is over`() =
        follows {
            assertEquals(listOf("a", "b", false), shown(0))
            mix(true) // said before the song changes
            assertNull(transitions.heard.value)
            assertEquals(listOf("a", "b", false), shown(0))
            play("b")
            assertEquals(SongPair("a", "b"), transitions.heard.value)
            assertEquals(listOf("a", "b", true), shown(0))
            assertEquals(listOf("b", "c", false), shown(1))
            mix(false)
            assertNull(transitions.heard.value)
            assertEquals(listOf("b", "c", false), shown(0))
        }

    @Test
    fun `a mix is shown until its window ends, though the player isn't done with it`() =
        follows {
            val told = ArrayList<Boolean>()
            val seen = launch { player().shownState.collect { told += it.isCrossfading } }
            delay(SEEN_MS)
            mix(true)
            play("b")
            assertEquals(MixOutlook.MIXING, transitions.outlook())
            MixWindow.ends()
            delay(SEEN_MS)
            assertNull(transitions.heard.value)
            assertEquals(listOf("b", "c", false), shown(0))
            assertEquals(true, control.value.isCrossfading, "Next, pause and seek go by this one")
            mix(false)
            MixWindow.begins()
            mix(true) // SimpMusic's own crossfade: shown for as long as it runs
            play("c")
            assertEquals(listOf("b", "c", true), shown(0))
            mix(false)
            assertEquals(listOf(false, true, false, true, false), told)
            seen.cancelAndJoin()
        }

    @Test
    fun `the pair that is heard is the real one after a jump or a step back`() =
        follows {
            play("c")
            mix(true)
            play("b")
            assertEquals(listOf("c", "b", true), shown(0))
            assertEquals(listOf("b", "c", false), shown(1))
            play("d") // and on, while that is still heard
            assertEquals(listOf("b", "d", true), shown(0))
            mix(false)
            assertEquals(listOf("d", null, false), shown(0))
        }

    @Test
    fun `a mix that is heard already when the overview opens is known`() =
        runBlocking {
            TransitionStudio.instance = studio(heard = pair) { true }
            play("b")
            mix(true)
            val job = launch { transitions.follow() }
            delay(SEEN_MS)
            assertEquals(listOf("a", "b", true), shown(0))
            job.cancelAndJoin()
        }

    @Test
    fun `the pair looked at stays while the queue has it`() =
        follows {
            val looked = SongPair("b", "c")
            fun at(by: Int = 0) = transitions.place(looked, steps = 1, by = by)?.let { listOf(it.pair, it.steps) }
            assertEquals(listOf(looked, 1), at())
            assertEquals(listOf(SongPair("c", "d"), 2), at(by = 1))
            play("b")
            assertEquals(listOf(looked, 0), at(), "the song before it ended")
            assertEquals(listOf(looked, 0), at(by = -1), "there is none before")
            play("c")
            assertEquals(listOf(SongPair("c", "d"), 0), at(), "it is gone")
        }

    @Test
    fun `a mix that can't be planned says why`() =
        follows {
            TransitionStudio.instance = studio(look = { error("no room") }) { true }
            val shown = transitions.overview(null, 0, 0)!!
            assertNull(shown.picture)
            assertEquals("no room", shown.fault)
            assertEquals(pair, shown.pair)
        }

    @Test
    fun `the player goes to shortly before the mix and plays`() =
        follows {
            control.value = control.value.copy(isPlaying = false)
            TransitionStudio.instance = studio { true }
            assertEquals(false, transitions.hear(SongPair("b", "c")), "only the playing song's")
            assertEquals(true, transitions.hear(pair))
            assertEquals(listOf(45f), wentTo, "90 s of 200, in percent")
            assertEquals(true, control.value.isPlaying)
        }

    @Test
    fun `the presets stand as in the other apps`() {
        val order = listOf("auto", "custom", "smooth", "rise", "wave", "blend", "slam", "melt", "afterglow", "surge", "dissolve", "none", "loop")
        assertEquals(order, TransitionPicture.PRESETS)
    }

    private fun track(id: String) =
        Track(
            album = null, artists = null, duration = null, durationSeconds = null, isAvailable = true, isExplicit = false, likeStatus = null, thumbnails = null,
            title = id, videoId = id, videoType = null, category = null, feedbackTokens = null, resultType = null,
        )

    private fun studio(look: (() -> TransitionPicture?)? = null, heard: SongPair? = null, play: suspend () -> Boolean) =
        object : TransitionStudio {
            override val changes = MutableStateFlow(0)

            override suspend fun look(pair: SongPair, positionSec: Double, lengthSec: Double) = look?.invoke()

            override suspend fun change(pair: SongPair, change: TransitionChange, positionSec: Double) = Unit

            override fun heard() = heard

            override suspend fun hearFrom(pair: SongPair, positionSec: Double) = 90.0

            override suspend fun preview(pair: SongPair, at: (Double) -> Unit) = play()
        }

    private fun player() =
        Proxy.newProxyInstance(MediaPlayerHandler::class.java.classLoader, arrayOf(MediaPlayerHandler::class.java)) { _, method, args ->
            when (method.name) {
                "getControlState" -> control
                "getQueueData" -> queue
                "getNowPlaying" -> playing
                "currentOrderIndex" -> songs.indexOfFirst { it.videoId == playing.value?.mediaId }
                "getProgress" -> 30_000L
                "getPlayerDuration" -> 200_000L
                "onPlayerEvent" ->
                    when (val event = args[0]) {
                        PlayerEvent.PlayPause -> onPlayer { control.value = control.value.copy(isPlaying = !control.value.isPlaying) }
                        is PlayerEvent.UpdateProgress -> wentTo += event.newProgress
                        else -> error("$event")
                    }
                else -> error("${method.name} was called")
            }
        } as MediaPlayerHandler

    private companion object {
        /** Until the change before was seen. */
        const val SEEN_MS = 30L
    }
}
