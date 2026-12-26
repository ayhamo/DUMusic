/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.data.model.searchResult.songs.SongsResult
import com.maxrave.kotlinytmusicscraper.YouTube
import com.maxrave.kotlinytmusicscraper.pages.SearchResult
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The first page of songs for [query]: as the account gets it, and what everyone gets.
 *
 * For some accounts YouTube Music leaves songs out of its answer that it shows without an account. So a signed-in user
 * gets both; the second is null without an account, and when it failed. The idea comes from Metrolist (GPL-3.0).
 */
internal suspend fun YouTube.searchSongs(query: String): Pair<Result<SearchResult>, SearchResult?> =
    withExtra(
        extra =
            if (cookie.isNullOrBlank()) {
                null
            } else {
                suspend { search(query, YouTube.SearchFilter.FILTER_SONG, withAccount = false) }
            },
    ) { search(query, YouTube.SearchFilter.FILTER_SONG) }

/** Runs [main] and [extra] together. [extra] may fail, and gets [patience] once [main] is done. */
internal suspend fun <A, B : Any> withExtra(
    extra: (suspend () -> Result<B>)?,
    patience: Duration = 3.seconds,
    main: suspend () -> Result<A>,
): Pair<Result<A>, B?> =
    coroutineScope {
        val second = extra?.let { async { it() } }
        val first = main()
        val answer = if (first.isSuccess) withTimeoutOrNull(patience) { second?.await() } else null
        second?.cancel()
        first to answer?.getOrNull()
    }

/** [page] leads, then the songs only [everyones] has, then the account's further pages in [more]. */
internal fun mergeSongs(
    page: List<SongsResult>,
    everyones: List<SongsResult>,
    more: List<SongsResult>,
): List<SongsResult> = (page + everyones + more).distinctBy { it.videoId }
