/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * A slide to the next cover that is interrupted, as by a change to the queue, stops where it is and leaves two halves
 * on the screen. Once nothing moves the covers any more, this puts the one of [page] in place.
 * [moving] hears of it, so that this is not taken for a swipe.
 */
@Composable
internal fun SettledCover(covers: PagerState, page: Int, moving: (Boolean) -> Unit) {
    val latest by rememberUpdatedState(page)
    LaunchedEffect(covers) {
        snapshotFlow { !covers.isScrollInProgress && covers.currentPageOffsetFraction != 0f }.collectLatest { between ->
            if (!between) return@collectLatest
            delay(300)
            moving(true)
            try {
                covers.scrollToPage(latest.coerceIn(0, (covers.pageCount - 1).coerceAtLeast(0)))
            } finally {
                moving(false)
            }
        }
    }
}
