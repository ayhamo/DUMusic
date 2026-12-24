/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork.automix

/** Where a player that ran on unheard goes back to: the second [heardSec] the mix was heard up to. Null when it isn't past it. */
internal fun backTo(heardSec: Double, playerSec: Double): Double? = heardSec.takeIf { playerSec - it > 0.15 }

/** Whether a next song that failed is opened once more. A paused mix waits: it would try for ever. */
internal fun opensAgain(failed: Boolean, playing: Boolean, sinceNanos: Long): Boolean = failed && playing && sinceNanos > 1_500_000_000L
