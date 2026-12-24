/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import com.simpmusic.media_jvm.mpv.MpvPlayer
import java.io.File
import kotlinx.coroutines.delay

/** Plays a rendered transition by itself, on a player that [open] gives paused and silent. */
internal class PreviewPlayer(private val open: (File, startSec: Double) -> MpvPlayer?) {
    /** From [startSec] to [endSec], saying where it is. Cancel to stop. */
    suspend fun play(file: File, speed: Double, startSec: Double, endSec: Double, at: (Double) -> Unit) {
        val player = open(file, startSec) ?: return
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
        } finally {
            player.release()
        }
    }

    private companion object {
        const val EVERY_MS = 50L
        const val STILL_MS = 5000L
    }
}
