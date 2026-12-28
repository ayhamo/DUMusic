/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** How much both songs give way in the middle of a crossfade: two loud ones together would go over full level. */
private const val ROOM = 0.17

/** The gains of the outgoing and the incoming song at [progress] (0..1) of a crossfade: together as loud as one song. */
internal fun fadeGains(progress: Float): Pair<Double, Double> {
    val angle = progress * PI / 2
    val room = 1 - ROOM * sin(2 * angle)
    return cos(angle) * room to sin(angle) * room
}
