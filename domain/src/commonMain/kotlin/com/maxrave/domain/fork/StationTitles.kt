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

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What an internet radio station says it plays right now. */
data class StationTitle(
    val stationId: String,
    val title: String,
)

object StationTitles {
    private val latest = MutableStateFlow<StationTitle?>(null)

    val now: StateFlow<StationTitle?> = latest.asStateFlow()

    fun of(stationId: String?): String? = latest.value?.takeIf { it.stationId == stationId }?.title

    /** A blank [title] means that the station stopped saying. */
    fun tell(
        stationId: String,
        title: String,
    ) {
        latest.value = title.trim().takeIf { it.isNotEmpty() }?.let { StationTitle(stationId, it) }
    }
}
