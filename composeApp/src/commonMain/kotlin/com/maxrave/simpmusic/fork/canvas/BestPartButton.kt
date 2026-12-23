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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.fork.canvas.BestPart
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
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .clip(CircleShape)
                .clickable(enabled = total > 0) { actions.onUIEvent(UIEvent.UpdateProgress(part.startMs * 100f / total)) }
                .padding(horizontal = 8.dp),
    ) {
        Icon(imageVector = SimpIcons.FastForward, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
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
