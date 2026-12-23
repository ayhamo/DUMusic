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
