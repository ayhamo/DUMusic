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
package com.maxrave.domain.fork.addons

import kotlinx.coroutines.flow.StateFlow

/** What the player screen shows and offers about addons. Not registered where addons aren't offered. */
interface AddonPlayback {
    /** Null while no addon is on: then nothing about addons is shown. */
    val quality: StateFlow<PlayingQuality?>

    /** An addon's id, [YOUTUBE], or null when the app chooses. */
    suspend fun choice(videoId: String): String?

    /** "Upgrade quality": asks the addons for the playing song afresh, also when YouTube was chosen for it. */
    suspend fun upgrade()

    /** Where the playing song comes from, now and every other time. Null lets the app choose again. */
    suspend fun choose(source: String?)

    companion object {
        const val YOUTUBE = "youtube"
    }
}

/** What is really being heard, not what was asked for. */
data class PlayingQuality(
    val videoId: String,
    /** Null while YouTube plays. */
    val badge: QualityBadge?,
    /** A copy is being looked for or compared. */
    val looking: Boolean,
    val addonId: String?,
    val addonName: String?,
    /** "FLAC 24-bit 96 kHz". */
    val details: String?,
    /** False for songs addons don't touch, such as downloads and the user's own files. */
    val changeable: Boolean,
)

enum class QualityBadge { ATMOS, HI_RES, LOSSLESS, HIGH }
