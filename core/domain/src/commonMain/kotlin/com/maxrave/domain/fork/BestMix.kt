/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.fork.BestMixResult.State
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Orders songs by how well each goes into the next. Set by the player that has the song analyses; iOS has none. */
interface MixSorter {
    /** The best order of [ids] after [before]; null while too few of them are analysed. */
    suspend fun order(before: String?, ids: List<String>): MixOrder?
}

/**
 * [order]: where each song should go, as indices into the songs asked about. [sorted]: how many of them could be placed.
 * [checked]: the pairs planned for it, and [onTheBeat] those next to each other now that mix on the beat.
 * [saved]: the pairs next to each other now that have a saved mix.
 */
class MixOrder(val order: List<Int>, val sorted: Int, val checked: Int, val onTheBeat: Int, val saved: Int)

/** What Best Mix did; the numbers are those of [MixOrder]. */
data class BestMixResult(val state: State, val sorted: Int = 0, val checked: Int = 0, val onTheBeat: Int = 0, val saved: Int = 0) {
    /** [MIXING]: refused, for a mix is playing. [QUEUE_CHANGED]: another queue came while it was sorted, and is left as it is. */
    enum class State { SORTED, ALREADY_BEST, TOO_FEW, MIXING, QUEUE_CHANGED }
}

/** Best Mix: puts the coming songs in the order that mixes best, and back. */
object BestMix {
    var sorter: MixSorter? = null

    /** The coming songs [before] Best Mix, and the order it [made] of them. */
    private class Sorted(val before: List<String>, val made: List<String>)

    private val last = MutableStateFlow<Sorted?>(null)

    /** Whether the order from before Best Mix can be brought back: not once the queue was put in another order since. */
    fun canRestore(handler: MediaPlayerHandler): Flow<Boolean> =
        combine(last, handler.queueData) { sorted, _ -> sorted != null && sorted.canGo(handler.playingAndComing().second) }.distinctUntilChanged()

    private fun Sorted.canGo(now: List<String>) = stands(now, made) && isRestorable(now, before)

    /** With too few of the coming songs analysed the sorter goes on to work on that. */
    suspend fun sort(handler: MediaPlayerHandler): BestMixResult {
        if (handler.isMixing()) return BestMixResult(State.MIXING)
        val (playing, coming) = handler.playingAndComing()
        val found = sorter?.order(playing, coming) ?: return BestMixResult(State.TOO_FEW)
        val state =
            when {
                handler.playingAndComing() != playing to coming -> State.QUEUE_CHANGED
                found.order == coming.indices.toList() -> State.ALREADY_BEST
                handler.isMixing() -> State.MIXING
                else -> State.SORTED
            }
        if (state == State.SORTED) {
            // pressed twice: Restore still goes back to the user's own order
            val before = last.value?.takeIf { stands(coming, it.made) && it.before.containsAll(coming) }?.before ?: coming
            last.value = Sorted(before, found.order.map { coming[it] })
            handler.reorderComing(found.order)
        }
        return BestMixResult(state, found.sorted, found.checked, found.onTheBeat, found.saved)
    }

    /** False when a mix is playing: another order would end it. An order made since stays as it is. */
    suspend fun restore(handler: MediaPlayerHandler): Boolean {
        if (handler.isMixing()) return false
        val sorted = last.value ?: return true
        last.value = null
        val now = handler.playingAndComing().second
        if (sorted.canGo(now)) handler.reorderComing(oldOrder(now, sorted.before))
        return true
    }

    private fun MediaPlayerHandler.isMixing() = controlState.value.isCrossfading

    private fun MediaPlayerHandler.playingAndComing(): Pair<String?, List<String>> {
        val ids = queueData.value?.data?.listTracks.orEmpty().map { it.videoId }
        val at = currentOrderIndex()
        return ids.getOrNull(at) to ids.drop(at + 1)
    }

    private suspend fun MediaPlayerHandler.reorderComing(order: List<Int>) {
        val first = currentOrderIndex() + 1
        for ((from, to) in moves(order)) moveForMix(first + from, first + to)
    }

    /** Whether [now] is still in the order Best Mix [made], songs that have played and those added since aside. */
    internal fun stands(now: List<String>, made: List<String>): Boolean {
        val known = made.toSet()
        val left = made.iterator()
        return now.filter { it in known }.all { id -> left.asSequence().any { it == id } }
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
