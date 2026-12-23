/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.common.MERGING_DATA_TYPE
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * The ISRCs (a recording's official code) the app came across, by video id. YouTube Music never says one, but
 * lyrics answers and Spotify do, and an addon's row with the same code is the same recording. Nothing is asked
 * just to learn one, and they are gone when the app closes.
 */
class IsrcMemory(
    private val maxSongs: Int = 1000,
) {
    private val known = MutableStateFlow<Map<String, String>>(emptyMap())

    /** The latest one learned for a song counts; the song learned longest ago is forgotten first. */
    fun learn(
        videoId: String?,
        isrc: String?,
    ) {
        val id = videoId?.plain()?.ifBlank { null } ?: return
        val code = isrc?.uppercase()?.filter { it in 'A'..'Z' || it in '0'..'9' }?.takeIf(SHAPE::matches) ?: return
        known.update { before ->
            if (before[id] == code) before else ((before - id) + (id to code)).entries.toList().takeLast(maxSongs).associate { it.key to it.value }
        }
    }

    fun of(videoId: String): String? = known.value[videoId.plain()]

    private fun String.plain() = removePrefix(MERGING_DATA_TYPE.VIDEO)

    private companion object {
        val SHAPE = Regex("[A-Z]{2}[A-Z0-9]{3}[0-9]{7}")
    }
}

/** The app's own. */
val KnownIsrcs = IsrcMemory()
