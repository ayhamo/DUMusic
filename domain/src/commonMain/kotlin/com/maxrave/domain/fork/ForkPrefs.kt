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

import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Our switches, stored beside SimpMusic's settings. All are off until the user turns them on. */
object ForkPrefs {
    /** PC: 5.1 and 7.1 go to the system as they are, Dolby and DTS untouched. */
    const val SURROUND_PASSTHROUGH = "fork_surround_passthrough"

    /** Next and Previous blend like the end of a song does, while crossfade is on. */
    const val CROSSFADE_ON_SKIP = "fork_crossfade_on_skip"

    /** Portable PC app: look for a new version at every start. */
    const val AUTO_UPDATE = "fork_auto_update"

    /** Songs of the user's own that YouTube has too count in its history. */
    const val OWN_IN_YOUTUBE_HISTORY = "fork_own_in_youtube_history"
}

fun DataStoreManager.forkSwitch(key: String): Flow<Boolean> = getString(key).map { it == DataStoreManager.TRUE }.distinctUntilChanged()

suspend fun DataStoreManager.setForkSwitch(
    key: String,
    on: Boolean,
) = putString(key, if (on) DataStoreManager.TRUE else DataStoreManager.FALSE)
