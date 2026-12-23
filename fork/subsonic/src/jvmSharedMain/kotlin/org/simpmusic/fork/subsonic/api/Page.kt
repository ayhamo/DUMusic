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
