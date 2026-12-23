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

/** One change to the queue, found by comparing it before and after. Positions are the ones the queue shows. */
sealed interface QueueChange<out T> {
    data class Added(
        val at: Int,
        val count: Int,
    ) : QueueChange<Nothing>

    data class Removed<T>(
        val at: Int,
        val songs: List<T>,
    ) : QueueChange<T>

    data class Moved(
        val from: Int,
        val to: Int,
    ) : QueueChange<Nothing>

    /** The same change after [dropped] songs left the front of the queue. Null when it reaches into those. */
    fun shifted(dropped: Int): QueueChange<T>? =
        when (this) {
            is Added -> copy(at = at - dropped).takeIf { it.at >= 0 }
            is Removed -> copy(at = at - dropped).takeIf { it.at >= 0 }
            is Moved -> copy(from = from - dropped, to = to - dropped).takeIf { it.from >= 0 && it.to >= 0 }
        }

    companion object {
        /** Null when nothing changed, or more than one add, removal or move did. */
        fun <T> between(
            before: List<T>,
            after: List<T>,
            id: (T) -> String,
        ): QueueChange<T>? {
            val old = before.map(id)
            val new = after.map(id)
            val start = old.zip(new).takeWhile { (a, b) -> a == b }.size
            val most = minOf(old.size, new.size) - start
            val end = (0 until most).takeWhile { old[old.lastIndex - it] == new[new.lastIndex - it] }.size
            val gone = old.subList(start, old.size - end)
            val come = new.subList(start, new.size - end)
            return when {
                gone.isEmpty() && come.isEmpty() -> null
                gone.isEmpty() -> Added(start, come.size)
                come.isEmpty() -> Removed(start, before.subList(start, start + gone.size).toList())
                gone.size != come.size -> null
                gone.drop(1) + gone.first() == come -> Moved(start, start + gone.lastIndex)
                listOf(gone.last()) + gone.dropLast(1) == come -> Moved(start + gone.lastIndex, start)
                else -> null
            }
        }

        /**
         * How many songs [now] lost off its front since it was [then]: a radio drops played songs there
         * and adds new ones at the end. Null when anything else changed.
         */
        fun droppedSince(
            then: List<String>,
            now: List<String>,
        ): Int? =
            (0..then.size).firstOrNull { dropped ->
                val rest = then.size - dropped
                rest <= now.size && (0 until rest).all { then[dropped + it] == now[it] }
            }?.takeIf { it < then.size || then.isEmpty() }
    }
}
