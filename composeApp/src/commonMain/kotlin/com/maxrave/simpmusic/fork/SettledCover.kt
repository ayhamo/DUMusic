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
