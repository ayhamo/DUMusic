/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import com.simpmusic.media_jvm.mpv.MpvPlayer
import java.io.File
import java.io.IOException
import kotlinx.coroutines.delay

/** Plays a rendered transition by itself, on a player that [open] gives paused and silent. */
internal class PreviewPlayer(private val open: (File, startSec: Double) -> MpvPlayer?) {
    /** From [startSec] to [endSec], saying where it is. Cancel to stop. Throws when it can't be played. */
    suspend fun play(file: File, speed: Double, startSec: Double, endSec: Double, at: (Double) -> Unit) {
        val player = open(file, startSec) ?: throw IOException("no player for the preview")
        try {
            player.songSpeed = speed.toFloat()
            player.setFadeGain(1.0)
            player.play()
            var last = startSec
            var still = 0
            // a player that no longer moves has ended or failed
            while (last < endSec && still < STILL_MS / EVERY_MS) {
                delay(EVERY_MS)
                val now = player.heardSecond
                still = if (now > last) 0 else still + 1
                last = maxOf(last, now)
                at(last)
            }
            if (last < endSec - NEAR_SEC) throw IOException("the preview stopped at $last of $endSec s")
        } finally {
            player.release()
        }
    }

    private companion object {
        const val EVERY_MS = 50L
        const val STILL_MS = 5000L

        /** The last that is heard may be said to be this long before the end. */
        const val NEAR_SEC = 2.0
    }
}
