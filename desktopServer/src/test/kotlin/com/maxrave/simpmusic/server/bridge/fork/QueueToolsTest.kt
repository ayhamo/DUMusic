/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.bridge.fork

import com.maxrave.domain.data.entities.SavedQueueEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.fork.EditableQueue
import com.maxrave.domain.fork.QueueUndo
import com.maxrave.domain.fork.SavedQueues
import com.maxrave.domain.manager.DataStoreManager
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

class QueueToolsTest {
    private class Queues : SavedQueues {
        val saved = MutableStateFlow(listOf(queue(1)))
        var asked = 0
        override val all: Flow<List<SavedQueueEntity>> = saved.onStart { asked++ }

        override fun saveCurrent() = Unit

        override fun play(queue: SavedQueueEntity) = Unit

        override fun delete(queue: SavedQueueEntity) = Unit
    }

    private object NoSongs : EditableQueue {
        override val tracks: Flow<List<Track>> = flowOf(emptyList())

        override fun playingAt() = 0

        override fun playerSize() = 0

        override suspend fun insertNext(song: Track) = Unit

        override fun remove(at: Int) = Unit

        override suspend fun move(
            from: Int,
            to: Int,
        ) = Unit
    }

    private val noSettings =
        Proxy.newProxyInstance(DataStoreManager::class.java.classLoader, arrayOf(DataStoreManager::class.java)) { _, method, _ ->
            error("${method.name} is not for this test")
        } as DataStoreManager

    @Test
    fun savedQueuesAreReadOnceWhileTheWindowListens() =
        runBlocking {
            val scope = CoroutineScope(coroutineContext + Job())
            val queues = Queues()
            val tools = QueueTools(QueueUndo(NoSongs, scope), queues, noSettings, scope)
            val window = launch { tools.changes.collect {} }
            withTimeout(5_000) { while (queues.saved.subscriptionCount.value == 0) delay(5) }
            repeat(3) { assertEquals(listOf(1L), tools.read().saved.map { it.id }) }
            assertEquals(1, queues.asked)

            queues.saved.value = listOf(queue(2), queue(1))
            withTimeout(5_000) { while (tools.read().saved.size != 2) delay(5) }
            assertEquals(1, queues.asked)

            // Nothing is kept for a window that is gone.
            window.cancel()
            withTimeout(5_000) { while (queues.saved.subscriptionCount.value != 0) delay(5) }
            delay(50)
            queues.saved.value = emptyList()
            assertEquals(emptyList<SavedQueueDto>(), tools.read().saved)
            assertEquals(2, queues.asked)
            scope.cancel()
        }

    private companion object {
        fun queue(id: Long) = SavedQueueEntity(id = id, name = "Queue $id", listTrack = emptyList(), trackIndex = 0, positionMs = 0)
    }
}
