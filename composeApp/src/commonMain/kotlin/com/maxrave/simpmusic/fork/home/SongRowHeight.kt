/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.maxrave.simpmusic.ui.theme.typo

/**
 * The height of one of Home's song rows: [least], where the 44 dp cover decides, or more when the title and the artist
 * need it at the chosen text size. The app's text size is in [typo] already, the system's in the conversion to dp.
 */
@Composable
internal fun songRowHeight(least: Dp): Dp {
    val texts = with(LocalDensity.current) { typo().titleSmall.fontSize.toDp() + typo().bodySmall.fontSize.toDp() }
    return maxOf(least, least - 44.dp + texts * LINE_HEIGHT + 3.dp)
}

/** Of the font size; enough for scripts with tall letters. */
private const val LINE_HEIGHT = 1.5f
