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

/**
 * The user's addons, as Settings shows and changes them. An addon's address holds the user's key, so it goes in
 * through [add] and never comes out: only its host does. Not registered where addons aren't offered (iOS).
 */
interface AddonSettings {
    /** In the order they are asked. */
    val addons: StateFlow<List<AddonRow>>

    /** Null when it was added, else why not, in words that can be shown. */
    suspend fun add(pasted: String): String?

    suspend fun setOrder(ids: List<String>)

    suspend fun setEnabled(id: String, on: Boolean)

    /** @param quality one of the row's [AddonRow.qualities], or null for the addon's best. */
    suspend fun setQuality(id: String, quality: String?)

    suspend fun setAgent(id: String, agent: AddonAgent)

    suspend fun setLimits(id: String, limits: AddonLimits)

    suspend fun remove(id: String)

    /** Asks the addon again what it is called and which qualities it has. The answer is as [add]'s. */
    suspend fun refresh(id: String): String?

    /** Why and until when it is left alone, or null. It changes with time, so ask again while it is shown. */
    fun pause(id: String): AddonPause?

    /** Ends a pause. */
    fun retry(id: String)

    /** Whether Dolby Atmos mixes are asked for and preferred. Off until the user turns it on. */
    val atmos: StateFlow<Boolean>

    suspend fun setAtmos(on: Boolean)

    /** Whether this device can decode them. The first answer takes a moment, so not on the UI's thread. */
    fun playsAtmos(): Boolean
}

data class AddonRow(
    val id: String,
    val name: String,
    /** The only part of its address that may be shown. */
    val host: String,
    val enabled: Boolean = true,
    /** Null: the addon's best. */
    val quality: String? = null,
    /** Empty when there is nothing to choose. */
    val qualities: List<AddonQuality> = emptyList(),
    val agent: AddonAgent = AddonAgent.FIREFOX,
    val limits: AddonLimits = AddonLimits.AUTOMATIC,
    /** False when its address can't be decrypted any more, as after a move to another device: it has to be added again. */
    val usable: Boolean = true,
)

data class AddonQuality(val value: String, val label: String)

/** @param untilMs epoch milliseconds. */
data class AddonPause(val why: String, val untilMs: Long)

/** The browser an addon sees. */
enum class AddonAgent { FIREFOX, EDGE }

/** How many streams an addon may be asked for. */
enum class AddonLimits {
    /** What the addon itself says. */
    AUTOMATIC,

    /** 5 a minute and 60 new files an hour. */
    TORBOX,

    /** 2 a minute and 30 new files an hour. */
    GENTLE,
    NONE,
}
