/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/**
 * One request for the same question asked twice, and its answer kept for a while (rulebook §6).
 * The work runs in [scope], not the caller's: a request that already reached
 * an addon runs out and is kept, even when the race that asked is over. Failures are not kept.
 */
internal class SharedCalls<K : Any, T>(private val scope: CoroutineScope, private val keepMs: Long, private val now: () -> Long) {
    private class Entry<T>(val work: Deferred<Result<T>>, val at: Long)

    private val entries = LinkedHashMap<K, Entry<T>>()

    suspend fun get(key: K, ask: suspend () -> T): T {
        val entry = synchronized(entries) {
            entries[key]?.takeIf { it.work.isActive || now() - it.at < keepMs }
                ?: Entry(scope.async { runCatching { ask() } }, now()).also {
                    entries.remove(key)
                    entries[key] = it
                    trim()
                }
        }
        val result = entry.work.await()
        if (result.isFailure) synchronized(entries) { if (entries[key] === entry) entries.remove(key) }
        return result.getOrThrow()
    }

    /** Drops the finished answers [match] picks; a running request is left to finish. */
    fun forget(match: (K) -> Boolean) {
        synchronized(entries) { entries.entries.removeAll { !it.value.work.isActive && match(it.key) } }
    }

    private fun trim() {
        val oldest = entries.entries.iterator()
        while (entries.size > MAX && oldest.hasNext()) if (!oldest.next().value.work.isActive) oldest.remove()
    }

    private companion object {
        const val MAX = 128
    }
}
