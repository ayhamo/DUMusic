/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.resolve

import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/** Runs lanes side by side; the first with an answer wins, and stops the others (rulebook §8.1.4). */
internal object Race {
    /** @param lanes best first: of answers that are ready together, the earlier lane's wins. */
    suspend fun <T : Any> first(lanes: List<suspend () -> T?>): T? = coroutineScope {
        val answers = Channel<Pair<Int, T?>>(Channel.UNLIMITED)
        lanes.forEachIndexed { i, lane -> launch { answers.send(i to lane()) } }
        var left = lanes.size
        var best: Pair<Int, T>? = null
        while (left > 0 && best == null) {
            val ready = mutableListOf(answers.receive())
            yield()
            while (true) ready += answers.tryReceive().getOrNull() ?: break
            left -= ready.size
            best = ready.mapNotNull { (i, answer) -> answer?.let { i to it } }.minByOrNull { it.first }
        }
        // A stopped lane sends nothing more; what it had already asked runs out and is kept (SharedCalls).
        coroutineContext.cancelChildren()
        best?.second
    }
}
