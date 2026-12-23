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

package com.maxrave.data.librarysync

import com.maxrave.common.fork.holdsOwnKey
import com.maxrave.common.fork.isOwnSong

/**
 * [arranged], the order after a change from the other device, which knows nothing of the user's own songs
 * here. Each own song stays behind the song it follows in [current], or at the top.
 */
internal fun keepOwnSongs(
    current: List<String>,
    arranged: List<String>,
): List<String> {
    val behind = mutableMapOf<String?, MutableList<String>>()
    var before: String? = null
    for (song in current) {
        if (isOwnSong(song)) behind.getOrPut(before) { mutableListOf() }.add(song) else before = song
    }
    val others = arranged.filterNot(::isOwnSong)
    return (behind[null].orEmpty() + others.flatMap { listOf(it) + behind[it].orEmpty() }).distinct()
}

/**
 * The cover a playlist here has once this arrives, [here] being the one it has now. An own cover is never
 * sent, so the other device can't know it: it would clear it with every rename.
 */
internal fun PlaylistMeta.coverOver(here: String?): String? = if (ownCover || here?.let(::holdsOwnKey) == true) here else thumbnail
