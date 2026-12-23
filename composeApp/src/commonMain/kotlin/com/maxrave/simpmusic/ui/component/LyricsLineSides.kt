/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.maxrave.domain.data.model.metadata.LineSide

/** The side of the duet line being drawn. Null, for every other song, leaves the line where it always was. */
private val LocalLineSide = compositionLocalOf<LineSide?> { null }

/** Draws one lyrics line, with its romanization and translation, on [side]. */
@Composable
internal fun OnLineSide(
    side: LineSide?,
    line: @Composable () -> Unit,
) = CompositionLocalProvider(LocalLineSide provides side, content = line)

@Composable
internal fun lineSideTextAlign(): TextAlign? =
    when (LocalLineSide.current) {
        null -> null
        LineSide.LEFT -> TextAlign.Left
        LineSide.RIGHT -> TextAlign.Right
        LineSide.CENTER -> TextAlign.Center
    }

/** The same for a line drawn word by word. */
@Composable
internal fun lineSideArrangement(wordGap: Dp): Arrangement.Horizontal =
    when (LocalLineSide.current) {
        null -> Arrangement.spacedBy(wordGap)
        LineSide.LEFT -> Arrangement.spacedBy(wordGap, AbsoluteAlignment.Left)
        LineSide.RIGHT -> Arrangement.spacedBy(wordGap, AbsoluteAlignment.Right)
        LineSide.CENTER -> Arrangement.spacedBy(wordGap, Alignment.CenterHorizontally)
    }
