/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** What [searchPatiently] knows at the end. An item in neither [found] nor [missing] was never really searched. */
internal class Searched<T, R>(
    val found: Map<T, R>,
    /** Searched, and YouTube Music has nothing that fits. */
    val missing: Set<T>,
    /** YouTube refused at least one search, so that this took longer or ended early. */
    val limited: Boolean,
    /** The last error that wasn't a refusal. */
    val failure: Throwable?,
)

/**
 * Searches for many songs, [together] at once, and waits when YouTube refuses.
 *
 * After a burst YouTube refuses every search from an address for some minutes, and asking on only prolongs that. So a
 * refusal pauses everything, each time in a row for longer, and from then on songs are searched one by one with a gap.
 * The refused ones are asked again. When the pauses are used up, the rest stays unsearched.
 * Follows Metrolist's SearchLimits (GPL-3.0), changed for DUMusic, 2026.
 *
 * [search] gives null for "nothing fits". [onProgress] gets how many are done and, during a pause, how long it takes.
 */
internal suspend fun <T : Any, R : Any> searchPatiently(
    items: List<T>,
    together: Int,
    search: suspend (T) -> Result<R?>,
    wait: suspend (Duration) -> Unit = { delay(it) },
    onProgress: suspend (done: Int, pause: Duration?) -> Unit,
): Searched<T, R> {
    val left = ArrayDeque(items)
    val found = LinkedHashMap<T, R>()
    val missing = LinkedHashSet<T>()
    var failure: Throwable? = null
    var limited = false
    var refusalsInARow = 0
    var pauses = 0
    while (left.isNotEmpty()) {
        val group = List(minOf(if (limited) 1 else together, left.size)) { left.removeFirst() }
        val answers = coroutineScope { group.map { item -> async { item to search(item) } }.awaitAll() }
        val refused = ArrayList<T>()
        answers.forEach { (item, answer) ->
            answer
                .onSuccess { match ->
                    if (match != null) {
                        found[item] = match
                    } else {
                        missing += item
                    }
                }.onFailure { error ->
                    if (error.isRefusal()) {
                        refused += item
                    } else {
                        failure = error
                    }
                }
        }
        left.addAll(0, refused)
        val done = items.size - left.size
        if (refused.isEmpty()) {
            refusalsInARow = 0
            onProgress(done, null)
            if (limited && left.isNotEmpty()) wait(GAP_AFTER_REFUSAL)
            continue
        }
        limited = true
        val pause = PAUSES.getOrNull(refusalsInARow++)
        if (pause == null || ++pauses > MOST_PAUSES) break
        onProgress(done, pause)
        wait(pause)
        onProgress(done, null)
    }
    return Searched(found, missing, limited, failure)
}

/** YouTube answers a burst with 429, or with Google's 403 page about automated requests. */
internal fun Throwable.isRefusal(): Boolean = this is ResponseException && response.status.value in RefusedStatuses

private val RefusedStatuses = setOf(403, 429)
internal val PAUSES = listOf(30.seconds, 1.minutes, 2.minutes, 3.minutes, 4.minutes, 5.minutes)

/** For a file so long that YouTube refuses again and again in between. */
internal const val MOST_PAUSES = 12
internal val GAP_AFTER_REFUSAL = 1.seconds
