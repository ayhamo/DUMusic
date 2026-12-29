/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** The synced lyrics saved on this device, so that a mix knows where a song is sung. */
object SavedLyrics {
    /** A song's lines, null without synced lyrics. Set by the lyrics repository. */
    var read: (suspend (videoId: String) -> List<SavedLine>?)? = null

    /**
     * Fetches and saves a song's lyrics when none are saved, and returns once that is over: a mix into it is planned before
     * it plays, which is when they were saved until now, and then planned otherwise the next time. Asks once for each song.
     */
    var fetch: (suspend (videoId: String, title: String, artist: String) -> Unit)? = null

    /** Goes up when any song's lyrics are saved. */
    val changes = MutableStateFlow(0)

    /** [of]: the [count] at which each song was last saved. [floor] stands in for a song that isn't in it. */
    private class Seen(val count: Int = 0, val floor: Int = 0, val of: Map<String, Int> = emptyMap())

    private val seen = MutableStateFlow(Seen())
    private const val KEPT = 500

    /** [videoId]'s lyrics were saved or removed, or something else its mix goes by has changed. */
    fun saved(videoId: String) {
        seen.update { s ->
            val n = s.count + 1
            // full: begun anew, and every song counts as changed once
            if (videoId !in s.of && s.of.size >= KEPT) Seen(n, n, mapOf(videoId to n)) else Seen(n, s.floor, s.of + (videoId to n))
        }
        changes.update { it + 1 }
    }

    /** Another number once [saved] was told of [a] or [b]; it never goes back. */
    fun stampOf(a: String, b: String): Int = seen.value.let { s -> maxOf(s.of[a] ?: s.floor, s.of[b] ?: s.floor) }
}

/** [words] as saved: with a `<mm:ss.xx>` before each word where the words are timed. */
class SavedLine(val startMs: Long, val endMs: Long?, val words: String)
