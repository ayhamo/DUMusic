package com.maxrave.domain.fork

import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Orders songs by how well each goes into the next. Set by the player that has the song analyses; iOS has none. */
interface MixSorter {
    /** Where each of [ids] should go after [before], as indices into [ids]; null while too few of them are analysed. */
    suspend fun order(before: String?, ids: List<String>): List<Int>?
}

/** Best Mix: puts the coming songs in the order that mixes best, and back. */
object BestMix {
    var sorter: MixSorter? = null

    private val previous = MutableStateFlow<List<String>?>(null)

    /** The coming songs as they were before Best Mix, while that can be brought back. */
    val undo: StateFlow<List<String>?> = previous

    /** False when too few of the coming songs are analysed; the sorter then works on that. */
    suspend fun sort(handler: MediaPlayerHandler): Boolean {
        val (playing, coming) = handler.playingAndComing()
        val order = sorter?.order(playing, coming) ?: return false
        if (handler.playingAndComing() != playing to coming) return true // the queue changed meanwhile
        if (order != coming.indices.toList()) {
            // pressed twice: Restore still goes back to the user's own order
            previous.value = previous.value?.takeIf { it.containsAll(coming) } ?: coming
            handler.reorderComing(order)
        }
        return true
    }

    suspend fun restore(handler: MediaPlayerHandler) {
        val old = previous.value ?: return
        previous.value = null
        handler.reorderComing(oldOrder(handler.playingAndComing().second, old))
    }

    private fun MediaPlayerHandler.playingAndComing(): Pair<String?, List<String>> {
        val ids = queueData.value?.data?.listTracks.orEmpty().map { it.videoId }
        val at = currentOrderIndex()
        return ids.getOrNull(at) to ids.drop(at + 1)
    }

    private suspend fun MediaPlayerHandler.reorderComing(order: List<Int>) {
        val first = currentOrderIndex() + 1
        for ((from, to) in moves(order)) swap(first + from, first + to)
    }

    /** The songs of [old] in that order, then the ones added since, as indices into [now]. */
    internal fun oldOrder(now: List<String>, old: List<String>): List<Int> {
        val left = old.withIndex().groupBy({ it.value }, { it.index }).mapValues { it.value.toMutableList() }
        val place = now.map { id -> left[id]?.removeFirstOrNull() ?: Int.MAX_VALUE }
        return now.indices.sortedBy { place[it] }
    }

    /** The single moves (from, to) that bring a list into [order]. */
    internal fun moves(order: List<Int>): List<Pair<Int, Int>> {
        val list = order.indices.toMutableList()
        return order.mapIndexedNotNull { to, song ->
            val from = list.indexOf(song)
            list.add(to, list.removeAt(from))
            (from to to).takeIf { from != to }
        }
    }
}
