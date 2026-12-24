/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
