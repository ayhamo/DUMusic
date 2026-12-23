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
package org.simpmusic.fork.ownmusic

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.simpmusic.fork.ownmusic.kept.KeptMusic

/** What the app starts with itself, so that the user's own music is up to date without a screen being open. */
class OwnBackground(
    private val sources: OwnSources,
    private val kept: KeptMusic,
    /** "Downloaded music only". */
    private val offline: Flow<Boolean>,
) {
    /** Goes on for as long as the app runs. */
    suspend fun run(): Unit = coroutineScope {
        launch { offline.distinctUntilChanged().drop(1).collect { sources.refresh() } }
        kept.start()
        // Until something is kept there is nothing to look after.
        kept.all.first { it.isNotEmpty() }
        sources.start()
    }
}
