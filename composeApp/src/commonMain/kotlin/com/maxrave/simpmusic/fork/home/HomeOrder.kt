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
