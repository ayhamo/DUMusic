/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.resolve

/** @param untilMs epoch milliseconds. */
data class SetAside(val why: String, val untilMs: Long)

/**
 * Leaves a failing addon alone for a while, so it doesn't cost every song its time. The five minutes
 * per source are the idea of Stash's LosslessSourceHealthGate (GPL-3.0, © 2026 Rawnald Clark,
 * github.com/rawnaldclark/Stash); no code of it is used.
 *
 * A song it doesn't have and a reached request limit are not faults.
 */
internal class AddonHealth(private val now: () -> Long) {
    private val faults = HashMap<String, Int>()
    private val aside = HashMap<String, SetAside>()

    @Synchronized
    fun setAside(addonId: String): SetAside? = aside[addonId]?.takeIf { it.untilMs > now() }

    /** It didn't answer, or not usably. The third time in a row counts. */
    @Synchronized
    fun fault(addonId: String, why: String) {
        val count = (faults[addonId] ?: 0) + 1
        if (count >= FAULTS) putAside(addonId, why) else faults[addonId] = count
    }

    /** It gave something else than it said. Once is enough. */
    @Synchronized
    fun wrongFile(addonId: String, why: String) = putAside(addonId, why)

    @Synchronized
    fun answered(addonId: String) {
        faults.remove(addonId)
    }

    /** It gave a good copy, or the user wants it asked again. */
    @Synchronized
    fun clear(addonId: String) {
        faults.remove(addonId)
        aside.remove(addonId)
    }

    private fun putAside(addonId: String, why: String) {
        faults.remove(addonId)
        aside[addonId] = SetAside(why, now() + ASIDE_MS)
    }

    private companion object {
        const val FAULTS = 3
        const val ASIDE_MS = 5 * 60_000L
    }
}
