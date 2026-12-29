/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.bridge.fork

import com.maxrave.domain.data.entities.SavedQueueEntity
import com.maxrave.domain.extension.now
import com.maxrave.domain.fork.PageSort
import com.maxrave.domain.fork.QueueUndo
import com.maxrave.domain.fork.SavedQueues
import com.maxrave.domain.fork.pageSort
import com.maxrave.domain.fork.setPageSort
import com.maxrave.domain.fork.wrappedRange
import com.maxrave.domain.fork.wrappedYearToShow
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.AnalyticsRepository
import com.maxrave.simpmusic.server.http.HttpFailure
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** What stands above the queue. [saved] is newest first. */
@Serializable
internal data class QueueToolsDto(val canUndo: Boolean, val saved: List<SavedQueueDto>)

/** A queue put aside, which stands on song [index] of its [size]. */
@Serializable
internal data class SavedQueueDto(val id: Long, val name: String, val index: Int, val size: Int, val positionMs: Long)

@Serializable
internal data class SavedQueueIdDto(val id: Long)

/** Asks for the order of a page's songs by their [titles]. A [sort] is the page's own from now on. */
@Serializable
internal data class SortPageDto(val id: String, val titles: List<String>, val sort: PageSort? = null)

/** [order]: the places the songs came from, in the order they stand now. */
@Serializable
internal data class SortedPageDto(val sort: PageSort, val order: List<Int>)

/** The year Wrapped is about. */
@Serializable
internal data class WrappedYearDto(val year: Int)

internal fun SavedQueueEntity.toDto() = SavedQueueDto(id, name, trackIndex, listTrack.size, positionMs)

/** Changes the queue and waits for it. What goes wrong is thrown here: in the undo's own scope it would end the server. */
internal suspend fun <T> QueueUndo.changed(edit: suspend () -> T): T {
    val result = CompletableDeferred<Result<T>>()
    change { result.complete(runCatching { edit() }) }
    return result.await().getOrThrow()
}

internal class QueueTools(
    private val undo: QueueUndo,
    private val savedQueues: SavedQueues,
    private val dataStore: DataStoreManager,
    scope: CoroutineScope,
) {
    /**
     * Only what is shown of them: the songs of every saved queue would stay in memory. Read once for all who ask while the
     * window listens, and forgotten when it stops.
     */
    private val savedShown: Flow<List<SavedQueueDto>> =
        savedQueues.all
            .map { queues -> queues.map { it.toDto() } }
            .retryWhen { _, _ -> // a failure would end the sharing for good
                delay(1_000)
                true
            }.shareIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), replay = 1)

    private val state: Flow<QueueToolsDto> = combine(undo.available, savedShown) { canUndo, saved -> QueueToolsDto(canUndo, saved) }

    val changes: Flow<Any?> = state.distinctUntilChanged()

    suspend fun read(): QueueToolsDto = state.first()

    suspend fun undo() = withContext(Dispatchers.Main) { undo.undo() }

    /** The player is asked for the second it is at, which it wants on the main thread. */
    suspend fun save() = withContext(Dispatchers.Main) { savedQueues.saveCurrent() }

    suspend fun play(id: Long) = savedQueues.play(saved(id))

    suspend fun delete(id: Long) = savedQueues.delete(saved(id))

    private suspend fun saved(id: Long): SavedQueueEntity =
        savedQueues.all.first().firstOrNull { it.id == id } ?: throw HttpFailure(HttpStatusCode.NotFound, "The queue is gone")

    suspend fun sort(page: SortPageDto): SortedPageDto {
        page.sort?.let { dataStore.setPageSort(page.id, it) }
        val sort = page.sort ?: dataStore.pageSort(page.id).first()
        return SortedPageDto(sort, sort.order(page.titles))
    }
}

/** The year Wrapped looks back on today. */
internal suspend fun AnalyticsRepository.wrappedYear(): Int =
    wrappedYearToShow(now().date) { year ->
        val (start, end) = wrappedRange(year)
        getPeriodStats(start, end).activeDays
    }
