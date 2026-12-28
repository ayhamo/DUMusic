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
// Written for DUMusic in 2026 with code from SimpMusic.
package com.maxrave.simpmusic.fork.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.fork.canvas.BestPart
import com.maxrave.fork.canvas.BestParts
import com.maxrave.fork.canvas.CanvasSettings
import com.maxrave.fork.canvas.SongPart
import com.maxrave.simpmusic.ui.icon.FastForward
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.screen.player.content.NowPlayingContentActions
import com.maxrave.simpmusic.ui.screen.player.content.NowPlayingContentState
import com.maxrave.simpmusic.viewModel.UIEvent
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.best_part

/** The best part of the song on screen, while its button has something to skip to. */
@Composable
internal fun NowPlayingContentState.bestPartAhead(): SongPart? {
    val part = bestPart() ?: return null
    // Off, only the button goes: the dot and the menu row stay.
    val on by koinInject<CanvasSettings>().bestPart.collectAsStateWithLifecycle(false)
    if (!on) return null
    return part.takeIf { !timelineState.isCrossfading && BestPart.showButton(timelineState.current, it.startMs, it.knownAtMs) }
}

/** Skips to the best part. Takes the place of the line between the two times while it shows. */
@Composable
internal fun BestPartButton(
    part: SongPart,
    state: NowPlayingContentState,
    actions: NowPlayingContentActions,
    style: TextStyle,
    color: Color,
) {
    val total = state.timelineState.total
    // text without a colour of its own takes its style's, an icon would be black
    val ink = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .clip(CircleShape)
                .clickable(enabled = total > 0) { actions.onUIEvent(UIEvent.UpdateProgress(part.startMs * 100f / total)) }
                .padding(horizontal = 8.dp),
    ) {
        Icon(imageVector = SimpIcons.FastForward, contentDescription = null, tint = ink, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = stringResource(Res.string.best_part), style = style, color = color, maxLines = 1)
    }
}

/** A dot on the seek bar where the best part begins. */
@Composable
internal fun BestPartMark(
    state: NowPlayingContentState,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val at = BestPart.markAt(state.bestPart()?.startMs, state.timelineState.total) ?: return
    Canvas(modifier) {
        drawCircle(color = color, radius = 3.dp.toPx(), center = Offset(size.width * at, size.height / 2))
    }
}

@Composable
private fun NowPlayingContentState.bestPart(): SongPart? {
    val part by koinInject<BestParts>().part.collectAsStateWithLifecycle()
    return part.takeIf { !timelineState.isLive }
}
