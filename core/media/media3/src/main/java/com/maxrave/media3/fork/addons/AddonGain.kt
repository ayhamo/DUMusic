/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork.addons

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import org.simpmusic.fork.addonplay.play.Leveler
import org.simpmusic.fork.addonplay.play.ReadyCopy
import java.nio.ByteBuffer

/**
 * Brings a copy to YouTube's level; everything else passes through untouched. One per player, first in its chain. It
 * learns of the copy from the player's media item, which is always set before the first sound of it.
 */
@OptIn(UnstableApi::class)
internal class AddonGain :
    BaseAudioProcessor(),
    Player.Listener {
    @Volatile
    private var gain = 1f
    private var leveler: Leveler? = null
    private var samples = FloatArray(0)

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) {
        gain = mediaItem?.addonCopy()?.gain ?: 1f
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val pcm = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        leveler = if (pcm && gain != 1f) Leveler(gain, inputAudioFormat.sampleRate, inputAudioFormat.channelCount) else null
        return if (leveler == null) AudioFormat.NOT_SET else inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val leveler = leveler ?: return
        val float = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val count = inputBuffer.remaining() / if (float) 4 else 2
        if (count == 0) return
        if (samples.size < count) samples = FloatArray(count)
        val out = replaceOutputBuffer(inputBuffer.remaining())
        for (i in 0 until count) samples[i] = if (float) inputBuffer.getFloat() else inputBuffer.getShort() / 32768f
        leveler.apply(samples, count)
        for (i in 0 until count) {
            if (float) out.putFloat(samples[i]) else out.putShort(Math.round(samples[i] * 32768f).coerceIn(-32768, 32767).toShort())
        }
        out.flip()
    }

    override fun onReset() {
        leveler = null
    }
}

/** The addon's copy this item plays, or null for everything else. */
internal fun MediaItem.addonCopy(): ReadyCopy? = localConfiguration?.tag as? ReadyCopy
