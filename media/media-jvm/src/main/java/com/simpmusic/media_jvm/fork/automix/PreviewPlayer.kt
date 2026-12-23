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
