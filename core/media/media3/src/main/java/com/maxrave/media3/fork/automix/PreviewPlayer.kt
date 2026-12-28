/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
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
    /** From [startSec] to [endSec], saying where it is. Cancel to stop. Throws when it can't be played. */
    suspend fun play(file: File, speed: Double, startSec: Double, endSec: Double, at: (Double) -> Unit): Unit =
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
                player.playerError?.let { throw it }
            } finally {
                player.release()
            }
        }

    private companion object {
        const val EVERY_MS = 50L
    }
}
