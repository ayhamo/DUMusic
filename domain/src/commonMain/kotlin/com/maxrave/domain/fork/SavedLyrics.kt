/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** The synced lyrics saved on this device, so that a mix knows where a song is sung. Nothing is fetched for it. */
object SavedLyrics {
    /** A song's lines, null without synced lyrics. Set by the lyrics repository. */
    var read: (suspend (videoId: String) -> List<SavedLine>?)? = null

    /** Goes up when lyrics are saved. */
    val changes = MutableStateFlow(0)

    fun saved() = changes.update { it + 1 }
}

/** [words] as saved: with a `<mm:ss.xx>` before each word where the words are timed. */
class SavedLine(val startMs: Long, val endMs: Long?, val words: String)
