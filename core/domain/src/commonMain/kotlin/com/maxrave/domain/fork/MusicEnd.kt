/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Where the music of the playing song ends, when SponsorBlock skips the rest of it: our mix comes before that. */
object MusicEnd {
    private val told = MutableStateFlow<Pair<String, Double>?>(null)
    private val count = MutableStateFlow(0)

    /** Goes up when an end is told or taken back. */
    val changes: StateFlow<Int> = count.asStateFlow()

    /** Whether songs are mixed by Automix now, the crossfade it goes by included. Kept by the players. */
    @Volatile
    var automixOn = false

    /** The playing song, when the user placed its mix after that end: then its last part isn't skipped. */
    @Volatile
    var mixedLater: String? = null

    /** Null [sec]: song [id] is music to its end. */
    fun tell(
        id: String,
        sec: Double?,
    ) {
        if (of(id) == sec) return
        told.value = sec?.let { id to it }
        count.update { it + 1 }
        SavedLyrics.saved(id) // what the players look at to plan a mix again that isn't being made yet
    }

    fun of(id: String): Double? = told.value?.takeIf { it.first == id }?.second
}
