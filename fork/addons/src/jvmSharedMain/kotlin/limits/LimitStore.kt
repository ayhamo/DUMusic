/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.limits

/** What is remembered of one addon's requests. Times are epoch milliseconds. */
data class LimitMemory(
    val uncached: List<Long> = emptyList(),
    /** The rate a 429 taught, and when. */
    val learnedPerMinute: Int? = null,
    val learnedAt: Long = 0,
)

/**
 * Where [LimitMemory] outlives the app: a service's hour doesn't restart with it. Kept by the addon's
 * id, never its address. Called with a lock held, so [save] should hand slow work on.
 */
interface LimitStore {
    fun load(addonId: String): LimitMemory?

    fun save(addonId: String, memory: LimitMemory)

    /** Forgets everything when the app closes. */
    object None : LimitStore {
        override fun load(addonId: String): LimitMemory? = null

        override fun save(addonId: String, memory: LimitMemory) = Unit
    }
}
