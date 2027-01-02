/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.data.db.SavedQueueDao
import com.maxrave.domain.data.entities.SavedQueueEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.handler.QueueData
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals

class SaveQueueOnceTest {
    private val rows = CopyOnWriteArrayList<SavedQueueEntity>()
    private val looks = AtomicInteger()

    @Volatile
    private var positionMs = 60_000L

    private val dao =
        object : SavedQueueDao {
            override fun all(): Flow<List<SavedQueueEntity>> = flowOf(rows.reversed())

            override suspend fun newest(): SavedQueueEntity? = rows.lastOrNull().also { delay(30) }

            override suspend fun insert(queue: SavedQueueEntity) {
                delay(30)
                rows += queue
                looks.incrementAndGet()
            }

            override suspend fun delete(id: Long) = Unit

            override suspend fun keepNewest(limit: Int) = Unit
        }

    private val song =
        Track(
            album = null,
            artists = null,
            duration = null,
            durationSeconds = null,
            isAvailable = true,
            isExplicit = false,
            likeStatus = null,
            thumbnails = null,
            title = "Song",
            videoId = "a",
            videoType = null,
            category = null,
            feedbackTokens = null,
            resultType = null,
        )
    private val queue = MutableStateFlow(QueueData(data = QueueData.Data(listTracks = listOf(song))))

    private val handler =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(MediaPlayerHandler::class.java)) { _, method, _ ->
            when (method.name) {
                "getQueueData" -> queue
                "currentOrderIndex" -> 0
                "getProgress" -> positionMs
                else -> error(method.name)
            }
        } as MediaPlayerHandler

    @Test
    fun `a double click saves the queue once, and a later save is another one`() =
        runBlocking {
            val queues = SavedQueuesImpl(dao, handler)
            queues.saveCurrent()
            positionMs += 200
            queues.saveCurrent()
            delay(500)
            assertEquals(1, rows.size)
            positionMs += 30_000
            queues.saveCurrent()
            withTimeout(5_000) { while (looks.get() < 2) delay(10) }
            assertEquals(2, rows.size)
        }
}
