/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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

    fun of(tracks: List<Track>): List<Track> = if (this == ORIGINAL) tracks else order(tracks.map { it.title }).map(tracks::get)

    /** The places the songs with these [titles] come from, in the order they are to stand. */
    fun order(titles: List<String>): List<Int> =
        when (this) {
            ORIGINAL -> titles.indices.toList()
            REVERSED -> titles.indices.reversed().toList()
            TITLE -> titles.indices.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { titles[it] })
            TITLE_REVERSED -> titles.indices.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { titles[it] })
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
