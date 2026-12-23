/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
