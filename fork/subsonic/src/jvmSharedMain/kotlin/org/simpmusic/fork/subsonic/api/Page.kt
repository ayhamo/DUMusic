/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.api

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** How many of something to get, and how many to skip. */
data class Page(val count: Int, val offset: Int = 0) {
    companion object {
        val NONE = Page(0)
    }
}

/** Reads [load] page by page until one comes back short, e.g. `pages(500) { search.allSongs(it) }`. */
fun <T> pages(size: Int, load: suspend (Page) -> List<T>): Flow<List<T>> = flow {
    require(size > 0) { "A page has to hold something" }
    var offset = 0
    do {
        val rows = load(Page(size, offset))
        if (rows.isNotEmpty()) emit(rows)
        offset += size
    } while (rows.size >= size)
}
