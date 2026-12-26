/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.utils.LocalResource
import kotlinx.coroutines.flow.Flow

/** How adding or removing a song went: [stored] here, and [missedOnYouTube] when the linked playlist there didn't get it. */
data class PlaylistChange(
    val stored: Boolean,
    val missedOnYouTube: Boolean,
)

/** Runs the change. It says how it went here first and on YouTube after that, so an error after a success is YouTube's. */
suspend fun Flow<LocalResource<String>>.playlistChange(): PlaylistChange {
    var stored = false
    var failed = false
    collect {
        if (it is LocalResource.Success) stored = true
        failed = it is LocalResource.Error
    }
    return PlaylistChange(stored, missedOnYouTube = stored && failed)
}

/** What several changes say at their end: what was done, with [some] when not all [wanted] are, and that YouTube missed any. */
suspend fun List<PlaylistChange>.told(
    wanted: Int,
    done: String,
    failed: String,
    missedOnYouTube: String,
    some: suspend (stored: Int, wanted: Int) -> String,
): List<String> =
    listOfNotNull(
        when (val stored = count { it.stored }) {
            0 -> failed
            wanted -> done
            else -> "$done: ${some(stored, wanted)}"
        },
        missedOnYouTube.takeIf { any { it.missedOnYouTube } },
    )
