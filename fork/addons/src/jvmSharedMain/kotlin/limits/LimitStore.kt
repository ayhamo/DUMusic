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
