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

package com.simpmusic.media_jvm.fork

import com.maxrave.domain.fork.ForkLoudness
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.StreamRepository
import com.simpmusic.media_jvm.mpv.MpvPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.pow

/**
 * "Normalize volume" on the PC: every mpv handle carries its own song's level, so both songs of a
 * crossfade are levelled, and the listener's volume is never touched.
 *
 * SimpMusic had this commented out here because it is built on Android's LoudnessEnhancer, which a PC
 * does not have, and because it reset the player's volume to full, which is the volume slider on a PC.
 */
class SongLoudness(
    private val scope: CoroutineScope,
    private val dataStoreManager: DataStoreManager,
    private val streamRepository: StreamRepository,
) {
    /** Keeps [player] at the level of song [videoId] until the handle is released. */
    fun follow(
        player: MpvPlayer,
        videoId: String,
    ) {
        player.followLoudness(scope.launch { gainDb(videoId).collect(player::setLoudnessGain) })
    }

    /** The song's level now, as a factor on its samples: a rendered mix holds two songs, each at its own. */
    suspend fun gain(videoId: String): Double = 10.0.pow(gainDb(videoId).first() / 20.0)

    private suspend fun gainDb(videoId: String) =
        combine(dataStoreManager.normalizeVolume, streamRepository.getFormatFlow(videoId)) { enabled, format ->
            if (enabled == DataStoreManager.TRUE) ForkLoudness.gainDb(format?.loudnessDb) else 0f
        }.distinctUntilChanged()
}

/** [gainDb] as a factor on mpv's `volume`, which mpv cubes before it multiplies the samples. */
internal fun mpvVolumeFactor(gainDb: Float): Double = 10.0.pow(gainDb / 60.0)
