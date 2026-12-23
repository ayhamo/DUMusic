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

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.maxrave.simpmusic.expect.ui.MediaPlayerView
import com.maxrave.simpmusic.ui.screen.player.content.isAnimatedArtwork
import com.maxrave.simpmusic.viewModel.NowPlayingScreenData

/** The album's animated cover over the still one, cut to its frame. Nothing for a song without one, or with a tall canvas. */
@Composable
internal fun BoxScope.MovingCover(canvas: NowPlayingScreenData.CanvasData?) {
    if (canvas == null || !canvas.isAnimatedArtwork()) return
    key(canvas.url) {
        // The clip's own first picture, so that the still cover doesn't show through while it loads.
        AsyncImage(model = canvas.thumbUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        MediaPlayerView(url = canvas.url, cropToBounds = true, modifier = Modifier.matchParentSize())
    }
}
