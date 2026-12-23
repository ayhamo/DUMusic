/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.home

/** The order of the sources on Home. A part is a source of the user's by its id, or one of the two below. */
object HomeOrder {
    const val PREF = "fork_home_order"
    const val YOUTUBE = "youtube"
    const val SPOTIFY = "spotify"

    /** Every part once: as [saved] has it, a source it doesn't know yet right before YouTube Music. */
    fun of(
        saved: String?,
        sources: List<String>,
    ): List<String> {
        val all = sources + YOUTUBE + SPOTIFY
        val known = saved.orEmpty().split(',').filter { it in all }.distinct()
        val order = (known + listOf(YOUTUBE, SPOTIFY).filter { it !in known }).toMutableList()
        order.addAll(order.indexOf(YOUTUBE), sources.filter { it !in known })
        return order
    }

    /** [order] with the parts in [shown] put as they are there; the parts the user couldn't see keep their place. */
    fun with(
        order: List<String>,
        shown: List<String>,
    ): List<String> {
        val next = shown.iterator()
        return order.map { if (it in shown) next.next() else it }
    }

    fun text(order: List<String>) = order.joinToString(",")
}
