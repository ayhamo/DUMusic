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
package org.simpmusic.fork.addons.limits

/**
 * Counts each addon's `/stream` requests against its limits (rulebook §4a). A request over them is
 * not made and not waited for: another addon may have the song now.
 */
internal class StreamLimiter(private val store: LimitStore, private val now: () -> Long) {
    private class Counts(var memory: LimitMemory) {
        val sent = ArrayDeque<Long>()
        var quietUntil = 0L
    }

    private val counts = HashMap<String, Counts>()

    /**
     * Takes a slot and returns 0, or returns how many ms until one is free.
     *
     * @param declared what the addon's manifest allows.
     * @param knownCached the row says its service has the file, so the hour's count doesn't stop it.
     */
    @Synchronized
    fun take(addonId: String, declared: StreamLimits, choice: LimitChoice, knownCached: Boolean): Long {
        val t = now()
        val c = current(addonId, t)
        val limits = choice.over(declared)
        val wait = when {
            c.quietUntil > t -> c.quietUntil - t
            limits == null -> 0L
            c.sent.size >= perMinute(limits, choice, c.memory, t) -> c.sent.first() + MINUTE - t
            !knownCached && c.memory.uncached.size >= limits.uncachedPerHour -> c.memory.uncached.first() + HOUR - t
            else -> 0L
        }
        if (wait <= 0) c.sent.addLast(t)
        return wait.coerceAtLeast(0)
    }

    /** The addon gave a file its service had to fetch. */
    @Synchronized
    fun gaveUncached(addonId: String) {
        val t = now()
        val c = current(addonId, t)
        remember(addonId, c, c.memory.copy(uncached = c.memory.uncached + t))
    }

    /** A 429: from now on only as many a minute as got through before it. Returns that number. */
    @Synchronized
    fun askedTooOften(addonId: String, retryAfterSec: Double?): Int {
        val t = now()
        val c = current(addonId, t)
        val gotThrough = (c.sent.size - 1).coerceAtLeast(1)
        c.quietUntil = t + ((retryAfterSec ?: 60.0).coerceIn(1.0, 3600.0) * 1000).toLong()
        val learned = minOf(gotThrough, learned(c.memory, t) ?: gotThrough)
        remember(addonId, c, c.memory.copy(learnedPerMinute = learned, learnedAt = t))
        return learned
    }

    private fun perMinute(limits: StreamLimits, choice: LimitChoice, memory: LimitMemory, t: Long): Int {
        val learned = if (choice == LimitChoice.AUTOMATIC) learned(memory, t) else null
        return minOf(limits.streamsPerMinute, learned ?: Int.MAX_VALUE)
    }

    /** Kept a day: addons change their limits, and a lowered one would never rise again. */
    private fun learned(memory: LimitMemory, t: Long) = memory.learnedPerMinute?.takeIf { t - memory.learnedAt in 0 until DAY }

    private fun remember(addonId: String, c: Counts, memory: LimitMemory) {
        c.memory = memory
        store.save(addonId, memory)
    }

    /** The counts with everything outside its window dropped, also times a changed clock left in the future. */
    private fun current(addonId: String, t: Long): Counts {
        val c = counts.getOrPut(addonId) { Counts(store.load(addonId) ?: LimitMemory()) }
        c.sent.removeAll { it > t || it <= t - MINUTE }
        c.memory = c.memory.copy(uncached = c.memory.uncached.filter { it <= t && it > t - HOUR }.sorted())
        return c
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
    }
}
