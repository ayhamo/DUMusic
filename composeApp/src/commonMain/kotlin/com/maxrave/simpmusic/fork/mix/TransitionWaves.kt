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
package com.maxrave.simpmusic.fork.mix

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.maxrave.domain.fork.TransitionPicture

/**
 * Both songs one above the other on the mix's clock: the sound, bright as far as it is heard, a line for the volume and a
 * thinner one for the bass. The mix's window is shaded. A dragged song tells [onMove] how many seconds it went on.
 */
@Composable
internal fun TransitionWaves(
    picture: TransitionPicture,
    playedAt: Double?,
    enabled: Boolean,
    onMove: (outgoing: Boolean, bySec: Double) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Wave(picture, picture.from, MaterialTheme.colorScheme.primary, playedAt, enabled) { onMove(true, it) }
        Wave(picture, picture.to, MaterialTheme.colorScheme.tertiary, playedAt, enabled) { onMove(false, it) }
    }
}

@Composable
private fun Wave(
    picture: TransitionPicture,
    song: TransitionPicture.Deck,
    color: Color,
    playedAt: Double?,
    enabled: Boolean,
    onMove: (bySec: Double) -> Unit,
) {
    var dragged by remember(picture) { mutableFloatStateOf(0f) }
    val window = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val line = MaterialTheme.colorScheme.outlineVariant
    val head = MaterialTheme.colorScheme.onSurface
    val span = picture.end - picture.start
    val drag =
        Modifier.pointerInput(picture, enabled) {
            if (!enabled) return@pointerInput
            detectHorizontalDragGestures(
                onDragCancel = { dragged = 0f },
                onDragEnd = {
                    // to the right: the song comes later, so less of it has played when the mix starts
                    val by = -dragged / size.width * span
                    dragged = 0f
                    if (by != 0.0) onMove(by)
                },
            ) { change, amount ->
                change.consume()
                dragged += amount
            }
        }
    Canvas(Modifier.fillMaxWidth().height(72.dp).clipToBounds().then(drag)) {
        fun x(sec: Double) = ((sec - picture.start) / span * size.width).toFloat()
        drawRect(window, Offset(x(0.0), 0f), Size(x(picture.seconds) - x(0.0), size.height))
        for (bar in picture.barLines) drawLine(line, Offset(x(bar), 0f), Offset(x(bar), size.height), 1.dp.toPx())
        bars(song, color, dragged)
        curve(song.volume, color, 2.dp.toPx())
        curve(song.bass, color.copy(alpha = 0.6f), 1.dp.toPx())
        if (playedAt != null) drawLine(head, Offset(x(playedAt), 0f), Offset(x(playedAt), size.height), 2.dp.toPx())
    }
}

/** The sound, moved by [shift] pixels while it is dragged; the faders stay where they are. */
private fun DrawScope.bars(
    song: TransitionPicture.Deck,
    color: Color,
    shift: Float,
) {
    val step = size.width / song.sound.size
    for (i in song.sound.indices) {
        val at = i * step + shift
        val height = song.sound[i] * size.height * 0.9f
        val heard = song.volume[(at / step).toInt().coerceIn(song.volume.indices)]
        drawRect(color.copy(alpha = 0.15f + 0.45f * heard), Offset(at, (size.height - height) / 2), Size(step, height))
    }
}

private fun DrawScope.curve(
    values: FloatArray,
    color: Color,
    width: Float,
) {
    val path = Path()
    values.forEachIndexed { i, v ->
        val x = i * size.width / (values.size - 1)
        val y = (size.height - width) * (1 - v) + width / 2
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color, style = Stroke(width))
}
