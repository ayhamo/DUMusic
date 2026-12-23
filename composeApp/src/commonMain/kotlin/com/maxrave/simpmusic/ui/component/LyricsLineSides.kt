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
