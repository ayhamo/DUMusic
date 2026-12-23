/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
