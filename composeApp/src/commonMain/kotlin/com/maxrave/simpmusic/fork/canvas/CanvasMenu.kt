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
package com.maxrave.simpmusic.fork.canvas

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.simpmusic.ui.component.ActionButton
import com.maxrave.simpmusic.ui.icon.Movie
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.icon.Star
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.canvas_on_this_song
import simpmusic.composeapp.generated.resources.your_best_part

/** Two rows in the playing song's menu. Each closes the menu and opens its sheet over the player. */
@Composable
fun CanvasMenuRows(
    isSong: Boolean,
    onCanvas: () -> Unit,
    onBestPart: () -> Unit,
    settings: CanvasSettingsViewModel = koinViewModel(),
) {
    val bestPart by settings.bestPart.collectAsStateWithLifecycle()
    val sources by settings.sources.collectAsStateWithLifecycle()
    if (isSong && sources.isNotEmpty()) ActionButton(icon = SimpIcons.Movie, text = Res.string.canvas_on_this_song, onClick = onCanvas)
    if (bestPart) ActionButton(icon = SimpIcons.Star, text = Res.string.your_best_part, onClick = onBestPart)
}

/** The open one of the two sheets; it closes when another song plays. */
@Composable
fun CanvasSheets(
    canvasFor: String?,
    bestPartFor: String?,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit,
    viewModel: SongCanvasViewModel = koinViewModel(),
) {
    if (canvasFor != null) SongCanvasSheet(songId = canvasFor, viewModel = viewModel, onDismiss = onDismiss)
    if (bestPartFor != null) {
        BestPartSheet(songId = bestPartFor, durationMs = durationMs, viewModel = viewModel, onSeek = onSeek, onDismiss = onDismiss)
    }
}
