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
package com.maxrave.media3.fork.automix

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Plays a rendered transition by itself, beside the app's own players. */
internal class PreviewPlayer(private val context: Context) {
    /** From [startSec] to [endSec], saying where it is. Cancel to stop. */
    suspend fun play(file: File, speed: Double, startSec: Double, endSec: Double, at: (Double) -> Unit) =
        withContext(Dispatchers.Main) {
            val player = ExoPlayer.Builder(context).build()
            try {
                val music = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
                player.setAudioAttributes(music, true)
                player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)), (startSec * 1000).toLong())
                player.setPlaybackSpeed(speed.toFloat())
                player.prepare()
                player.play()
                // it stops by itself for a call or another app: the preview is then over
                while (player.playWhenReady && player.playerError == null && player.playbackState != Player.STATE_ENDED) {
                    val now = player.currentPosition / 1000.0
                    if (now >= endSec) break
                    at(now)
                    delay(EVERY_MS)
                }
            } finally {
                player.release()
            }
        }

    private companion object {
        const val EVERY_MS = 50L
    }
}
