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
package com.maxrave.domain.fork

import com.maxrave.domain.data.entities.SongEntity
import kotlinx.coroutines.flow.Flow

/** The user's own songs that play without a network: the device's files and what is kept offline. */
interface OwnOnDevice {
    /** The kept songs; the device's own files aren't in it. Emits again when one comes or goes. */
    val kept: Flow<List<SongEntity>>

    /** Song [id], or null when it isn't on this device. */
    suspend fun find(id: String): SongEntity?

    /** Takes a kept song off this device. */
    suspend fun remove(id: String)
}
