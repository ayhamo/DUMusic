/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.fork.BestMixResult.State
import com.maxrave.domain.mediaservice.handler.ControlState
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.domain.mediaservice.handler.RepeatState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** What Best Mix says it did. The first song plays, unless [at] says another. */
class BestMixSortTest {
    private val control = MutableStateFlow(ControlState(isPlaying = true, isShuffle = false, repeatState = RepeatState.None, isLiked = false, isNextAvailable = true, isPreviousAvailable = true, isCrossfading = false, volume = 1f))
    private val queue = MutableStateFlow<QueueData?>(null)
    private var at = 0
    private val player =
        Proxy.newProxyInstance(MediaPlayerHandler::class.java.classLoader, arrayOf(MediaPlayerHandler::class.java)) { _, method, args ->
            when (method.name) {
                "getControlState" -> control
                "getQueueData" -> queue
                "currentOrderIndex" -> at
                "moveForMix" -> songs(ids().toMutableList().also { it.add(args[1] as Int, it.removeAt(args[0] as Int)) })
                else -> error("${method.name} was called")
            }
        } as MediaPlayerHandler

    private fun songs(ids: List<String>) {
        queue.value = QueueData(data = QueueData.Data(listTracks = ids.map(::track)))
    }

    private fun ids() = queue.value!!.data.listTracks.map { it.videoId }

    private fun sorter(found: suspend () -> List<Int>?) {
        BestMix.sorter =
            object : MixSorter {
                override suspend fun order(before: String?, ids: List<String>) = found()?.let { MixOrder(it, sorted = 3, checked = 5, onTheBeat = 2, saved = 1) }
            }
    }

    private fun mix(on: Boolean) {
        control.value = control.value.copy(isCrossfading = on)
    }

    @AfterTest
    fun away() {
        BestMix.sorter = null
    }

    @Test
    fun `it says how many songs it sorted and brings them back`() =
        runBlocking {
            songs(listOf("a", "b", "c", "d"))
            sorter { listOf(2, 0, 1) }
            assertEquals(BestMixResult(State.SORTED, 3, 5, 2, 1), BestMix.sort(player))
            assertEquals(listOf("a", "d", "b", "c"), ids())
            assertEquals(true, BestMix.restore(player))
            assertEquals(listOf("a", "b", "c", "d"), ids())
        }

    @Test
    fun `nothing moves in the best order or with too few songs`() =
        runBlocking {
            songs(listOf("a", "b", "c", "d"))
            sorter { listOf(0, 1, 2) }
            assertEquals(BestMixResult(State.ALREADY_BEST, 3, 5, 2, 1), BestMix.sort(player))
            sorter { null }
            assertEquals(State.TOO_FEW, BestMix.sort(player).state)
            assertEquals(listOf("a", "b", "c", "d"), ids())
        }

    @Test
    fun `another queue stays as it is`() =
        runBlocking {
            songs(listOf("a", "b", "c", "d"))
            sorter { songs(listOf("x", "y", "z")); listOf(2, 0, 1) }
            assertEquals(State.QUEUE_CHANGED, BestMix.sort(player).state)
            assertEquals(listOf("x", "y", "z"), ids())
        }

    @Test
    fun `neither way changes the queue while a mix plays`() =
        runBlocking {
            songs(listOf("a", "b", "c", "d"))
            sorter { mix(true); listOf(2, 0, 1) } // it begins while the songs are sorted
            assertEquals(State.MIXING, BestMix.sort(player).state)
            sorter { error("asked during a mix") }
            assertEquals(State.MIXING, BestMix.sort(player).state)
            assertEquals(listOf("a", "b", "c", "d"), ids())
            mix(false)
            sorter { listOf(2, 0, 1) }
            BestMix.sort(player)
            mix(true)
            assertEquals(false, BestMix.restore(player))
            assertEquals(listOf("a", "d", "b", "c"), ids())
            mix(false)
            assertEquals(true, BestMix.restore(player), "Restore is still there after the mix")
            assertEquals(listOf("a", "b", "c", "d"), ids())
        }

    private suspend fun canRestore() = BestMix.canRestore(player).first()

    @Test
    fun `an order made since is not undone`() =
        runBlocking {
            songs(listOf("a", "b", "c", "d"))
            sorter { listOf(2, 0, 1) }
            BestMix.sort(player)
            assertEquals(true, canRestore())
            songs(listOf("b", "c", "a", "d")) // the playlist is played again, shuffled
            assertEquals(false, canRestore())
            assertEquals(true, BestMix.restore(player))
            assertEquals(listOf("b", "c", "a", "d"), ids())
        }

    @Test
    fun `songs that have played and a radio's songs don't end it`() =
        runBlocking {
            songs(listOf("a", "b", "c", "d", "e"))
            sorter { listOf(3, 2, 0, 1) }
            BestMix.sort(player)
            assertEquals(listOf("a", "e", "d", "b", "c"), ids())
            at = 1
            songs(ids() + "radio")
            assertEquals(true, canRestore())
            assertEquals(true, BestMix.restore(player))
            assertEquals(listOf("a", "e", "b", "c", "d", "radio"), ids())
            assertEquals(false, canRestore())
        }

    @Test
    fun `sorted twice it goes back to the user's own order`() =
        runBlocking {
            songs(listOf("a", "b", "c", "d"))
            sorter { listOf(2, 0, 1) }
            BestMix.sort(player)
            BestMix.sort(player)
            assertEquals(listOf("a", "c", "d", "b"), ids())
            BestMix.restore(player)
            assertEquals(listOf("a", "b", "c", "d"), ids())
        }

    private fun track(id: String) =
        Track(
            album = null, artists = null, duration = null, durationSeconds = null, isAvailable = false, isExplicit = false, likeStatus = null, thumbnails = null,
            title = id, videoId = id, videoType = null, category = null, feedbackTokens = null, resultType = null,
        )
}
