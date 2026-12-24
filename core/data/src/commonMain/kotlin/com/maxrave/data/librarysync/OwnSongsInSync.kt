/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
