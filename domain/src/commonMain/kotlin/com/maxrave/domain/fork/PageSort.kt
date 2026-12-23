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

package com.maxrave.domain.fork

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The order of the songs on an album or playlist page, and of the queue played from it.
 *
 * YouTube does not say when a song was added. It adds new songs at the end of a playlist, so
 * [REVERSED] is also newest first.
 */
enum class PageSort {
    ORIGINAL,
    REVERSED,
    TITLE,
    TITLE_REVERSED,
    ;

    fun of(tracks: List<Track>): List<Track> =
        when (this) {
            ORIGINAL -> tracks
            REVERSED -> tracks.asReversed().toList()
            TITLE -> tracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            TITLE_REVERSED -> tracks.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.title })
        }
}

/** Each page keeps its own order. */
fun DataStoreManager.pageSort(pageId: String): Flow<PageSort> =
    getString(pageSortKey(pageId)).map { saved -> PageSort.entries.firstOrNull { it.name == saved } ?: PageSort.ORIGINAL }.distinctUntilChanged()

suspend fun DataStoreManager.setPageSort(
    pageId: String,
    sort: PageSort,
) = putString(pageSortKey(pageId), sort.name)

private fun pageSortKey(pageId: String) = "fork_page_sort_${pageId.removePrefix("VL")}"
