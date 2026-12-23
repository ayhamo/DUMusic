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
package com.maxrave.domain.fork

import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Orders songs by how well each goes into the next. Set by the player that has the song analyses; iOS has none. */
interface MixSorter {
    /** Where each of [ids] should go after [before], as indices into [ids]; null while too few of them are analysed. */
    suspend fun order(before: String?, ids: List<String>): List<Int>?
}

/** Best Mix: puts the coming songs in the order that mixes best, and back. */
object BestMix {
    var sorter: MixSorter? = null

    private val previous = MutableStateFlow<List<String>?>(null)

    /** Whether the order from before Best Mix can be brought back. */
    fun canRestore(handler: MediaPlayerHandler): Flow<Boolean> =
        combine(previous, handler.queueData) { old, _ -> old != null && isRestorable(handler.playingAndComing().second, old) }.distinctUntilChanged()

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

    /** Whether [now] is still the queue [old] was, songs a radio added aside, and stands in another order. */
    internal fun isRestorable(now: List<String>, old: List<String>): Boolean {
        val known = old.toSet()
        return now.count { it in known } * 2 > now.size && oldOrder(now, old) != now.indices.toList()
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
