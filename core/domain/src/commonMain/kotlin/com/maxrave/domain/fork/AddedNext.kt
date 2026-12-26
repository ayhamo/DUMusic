/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlin.concurrent.Volatile
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * The songs the user put right after the current one, in the order they play. They stay there when shuffle is
 * turned on or off, and songs added one by one play in the order they were added.
 *
 * The rules are Metrolist's (MusicQueue, https://github.com/MetrolistGroup/Metrolist, GPL-3.0). The code is ours.
 *
 * Songs are told apart by identity: a queue can hold the same one twice. An "order" is the queue as it plays, and
 * "current" the place of the current song in it.
 */
class AddedNext<T : Any> {
    private val songs = MutableStateFlow<List<T>>(emptyList())

    /** The song a crossfade has picked. It plays next too, but nobody added it. */
    @Volatile
    private var fadeTarget: T? = null

    private fun isAdded(song: T) = songs.value.any { it === song }

    fun fadesTo(song: T) {
        fadeTarget = song
    }

    /** How many songs from place [from] on are to play next, without a gap. */
    fun countFrom(
        from: Int,
        songAt: (Int) -> T?,
    ): Int {
        var count = 0
        while (songAt(from + count)?.let { it === fadeTarget || isAdded(it) } == true) count++
        return count
    }

    /** [song] was put behind [skipped] of these songs. */
    fun add(
        song: T,
        skipped: Int,
    ) = songs.update { all ->
        val at = skipped.coerceIn(0, all.size)
        all.take(at) + song + all.drop(at)
    }

    fun remove(song: T) = songs.update { all -> all.filterNot { it === song } }

    fun replace(
        old: T,
        new: T,
    ) = songs.update { all -> all.map { if (it === old) new else it } }

    fun clear() {
        fadeTarget = null
        songs.value = emptyList()
    }

    /** Another song is the current one: it and those before it have had their turn. */
    fun currentChanged(
        order: List<T>,
        current: Int,
    ) {
        fadeTarget = null
        settle(order, current)
    }

    /**
     * A song was moved to place [to]. Right after the current one, or between two of these songs, it becomes one
     * of them, if the user moved it ([byHand]). One of them stays one as long as it is not moved away from the others.
     */
    fun moved(
        order: List<T>,
        current: Int,
        to: Int,
        byHand: Boolean = true,
    ) {
        val song = order.getOrNull(to) ?: return
        val before = order.getOrNull(to - 1)
        val after = order.getOrNull(to + 1)
        val was = isAdded(song)
        val joins =
            current >= 0 &&
                when {
                    to <= current -> false
                    to == current + 1 -> was || byHand
                    before == null || !isAdded(before) -> false
                    else -> was || (byHand && after != null && isAdded(after))
                }
        if (!joins) remove(song) else if (!was) songs.update { it + song }
        settle(order, current)
    }

    /** Keeps only what is still ahead, in the order it plays. */
    private fun settle(
        order: List<T>,
        current: Int,
    ) {
        if (songs.value.isEmpty()) return
        val ahead = order.drop(current + 1)
        songs.update { all -> ahead.filter { song -> all.any { it === song } } }
    }

    /** Shuffle was turned on: the places in [queue], the current song first, then these, then the rest at random. */
    fun shuffled(
        queue: List<T>,
        current: Int,
        random: Random = Random,
    ): List<Int> {
        val first = (if (current in queue.indices) listOf(current) else emptyList()) + placesIn(queue, current)
        return first + (queue.indices - first.toSet()).shuffled(random)
    }

    /** Shuffle was turned off: the places in [queue] in its own order, with these songs right after the current one. */
    fun unshuffled(
        queue: List<T>,
        current: Int,
    ): List<Int> {
        if (current !in queue.indices) return queue.indices.toList()
        val next = placesIn(queue, current)
        val rest = queue.indices - next.toSet()
        val at = rest.indexOf(current) + 1
        return rest.take(at) + next + rest.drop(at)
    }

    private fun placesIn(
        queue: List<T>,
        current: Int,
    ): List<Int> = songs.value.map { song -> queue.indexOfFirst { it === song } }.filter { it >= 0 && it != current }.distinct()
}
