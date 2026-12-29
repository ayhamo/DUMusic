/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.maxrave.domain.fork.DrawingChange
import com.maxrave.domain.fork.TransitionOverview
import com.maxrave.domain.fork.TransitionPicture
import kotlin.math.abs
import kotlinx.coroutines.delay

private val HEIGHT = 220.dp

/** The line of a curve. */
private val STROKE = 2.5.dp

/** How far from a point, and from the line, a finger catches it. */
private val REACH = 24.dp
private val NEAR = 16.dp

/** What of the sound is seen where the song isn't heard. */
private const val UNHEARD = 0.25f

/** What the finger did goes back after this when no new picture came: it was refused. */
private const val REFUSED_MS = 3000L

/** The colours of the overview. The volume has each song's own, [from] and [to]. */
internal class MixInks(
    val low: Color,
    val mid: Color,
    /** The mids' edge, and their place in the legend. */
    val midEdge: Color,
    val high: Color,
    val from: Color,
    val to: Color,
    private val eq: Color,
    private val effect: Color,
    private val fx: Color,
    private val looping: Color,
    val playhead: Color,
    val key: Color,
) {
    /** A lane by the mix file's name; null for the volume. */
    fun lane(name: String): Color? =
        when (name) {
            "eq" -> eq
            "effect" -> effect
            "fx" -> fx
            "looping" -> looping
            else -> null
        }

    fun curve(
        name: String,
        outgoing: Boolean,
    ): Color =
        when (name) {
            "bass" -> eq
            "mid" -> eq.copy(alpha = 0.47f)
            "high" -> eq.copy(alpha = 0.67f)
            "lowpass" -> effect
            "highpass", "noise" -> effect.copy(alpha = 0.67f)
            "echo" -> fx
            "reverb" -> fx.copy(alpha = 0.73f)
            "delay" -> fx.copy(alpha = 0.53f)
            else -> if (outgoing) from else to
        }
}

@Composable
internal fun mixInks(): MixInks {
    val scheme = MaterialTheme.colorScheme
    val light = scheme.surfaceContainerLow.luminance() > 0.5f
    return remember(light, scheme.primary, scheme.tertiary) {
        fun ink(rgb: Long) = Color(rgb).let { if (light) it.darkened() else it }
        MixInks(
            low = ink(0xFF1432B4),
            mid = ink(0xFF844C1A),
            midEdge = ink(0xFFC68434),
            high = ink(0xFFCBC3B3),
            from = scheme.primary,
            to = scheme.tertiary,
            eq = ink(0xFFFFD035),
            effect = ink(0xFFEF97FF),
            fx = ink(0xFFDADADA),
            looping = ink(0xFFFFA500),
            playhead = ink(0xFF1ED760),
            key = ink(0xFF1ED7B5),
        )
    }
}

/** The same hue, dark enough to be seen on a light ground. */
private fun Color.darkened(): Color {
    val now = (maxOf(red, green, blue) + minOf(red, green, blue)) / 2
    val most = 0.4f
    if (now <= most) return this
    val share = (1 - abs(2 * most - 1)) / (1 - abs(2 * now - 1)).coerceAtLeast(1e-3f)

    fun dark(part: Float) = (most + (part - now) * share).coerceIn(0f, 1f)
    return Color(dark(red), dark(green), dark(blue), alpha)
}

/**
 * Both songs of a mix, one over the other: their sound, the bars of the mix and its curves. A song is dragged along, or
 * with [drawnCurve] the points of that curve are. [onMove] and [onDragging] tell song seconds as far as the finger went;
 * see [pulled] for where the song lands. [playedAt] is read while drawing, so that the playhead moves alone.
 */
@Composable
internal fun TransitionWaves(
    picture: TransitionPicture,
    playedAt: () -> Double?,
    movable: Boolean,
    drawnCurve: String?,
    selected: CurvePoint?,
    onSelect: (CurvePoint?) -> Unit,
    onMove: (outgoing: Boolean, bySec: Double) -> Unit,
    onDragging: (outgoing: Boolean, bySec: Double?) -> Unit,
    onDraw: (DrawingChange.Line) -> Unit,
    modifier: Modifier = Modifier,
) {
    val inks = mixInks()
    val pull = remember(picture) { mutableStateOf<Pull?>(null) }
    val hand = remember(picture, drawnCurve) { drawnCurve?.let { CurveHand(picture, it) } }
    var dragging by remember(picture) { mutableStateOf(false) }
    var released by remember(picture) { mutableIntStateOf(0) }
    LaunchedEffect(picture, released) {
        if (released == 0) return@LaunchedEffect
        delay(REFUSED_MS)
        if (!dragging) pull.value = null
        hand?.forget()
    }
    val select by rememberUpdatedState(onSelect)
    val move by rememberUpdatedState(onMove)
    val tell by rememberUpdatedState(onDragging)
    val draw by rememberUpdatedState(onDraw)

    val touch =
        if (hand != null) {
            Modifier.pointerInput(hand) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val place = MixPlace(picture, size.width.toFloat(), size.height.toFloat(), density)
                    if (!hand.press(place, down.position, REACH.toPx(), NEAR.toPx())) return@awaitEachGesture
                    down.consume()
                    var lifted = false
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                            if (change == null || change.isConsumed) break
                            change.consume()
                            if (change.changedToUpIgnoreConsumed()) {
                                lifted = true
                                break
                            }
                            hand.drag(place, change.position, viewConfiguration.touchSlop)
                        }
                    } finally {
                        if (!lifted) hand.letGo()
                    }
                    val done = (if (lifted) hand.release() else null) ?: return@awaitEachGesture
                    done.line?.let {
                        released++
                        draw(it)
                    }
                    select(done.select)
                }
            }
        } else if (movable) {
            Modifier.pointerInput(picture) {
                var outgoing = true
                var dragged = 0f

                // to the right a song comes later, so less of it has played when the mix starts
                fun by(): Double {
                    val overview = picture.overview
                    val rate = (if (outgoing) overview.from else overview.to).rate
                    val by = -dragged / size.width.coerceAtLeast(1) * (overview.end - overview.start) * rate
                    return if (by.isFinite()) by else 0.0
                }

                fun stop() {
                    dragging = false
                    tell(outgoing, null)
                }
                try {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            outgoing = it.y < size.height / 2
                            dragged = 0f
                            dragging = true
                        },
                        onDragEnd = {
                            val by = by()
                            // the song stays where it lands until the next picture comes
                            pull.value = pulled(picture, outgoing, by).let { it.copy(seen = it.by) }.takeIf { it.by != 0.0 }
                            released++
                            stop()
                            if (by != 0.0) move(outgoing, by)
                        },
                        onDragCancel = {
                            pull.value = null
                            stop()
                        },
                    ) { change, amount ->
                        change.consume()
                        dragged += amount
                        val by = by()
                        pull.value = pulled(picture, outgoing, by)
                        tell(outgoing, by)
                    }
                } finally {
                    // another picture came while the finger was down
                    if (dragging) stop()
                }
            }
        } else {
            Modifier
        }

    Box(modifier.fillMaxWidth().height(HEIGHT).clipToBounds().then(touch)) {
        val whole = Modifier.matchParentSize()
        Sounds(picture, inks, pull, whole)
        Curves(picture, inks, drawnCurve, hand, whole)
        Canvas(whole) {
            val at = playedAt()
            if (at == null || !at.isFinite()) return@Canvas
            val x = MixPlace(picture, size.width, size.height, density).x(at)
            drawLine(inks.playhead, Offset(x, 4.dp.toPx()), Offset(x, size.height - 4.dp.toPx()), STROKE.toPx())
        }
        if (hand != null && drawnCurve != null) Points(picture, inks, drawnCurve, hand, selected, whole)
    }
}

/** The filled shapes of one song's bands. */
private class SoundPaths(val low: Path, val mid: Path, val midEdge: Path, val high: Path)

/** The mix's window with its beats, and both songs' sound in a layer of its own, which the playhead doesn't redraw. */
@Composable
private fun Sounds(
    picture: TransitionPicture,
    inks: MixInks,
    pull: State<Pull?>,
    modifier: Modifier,
) {
    val window = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val bar = MaterialTheme.colorScheme.outlineVariant
    val beat = bar.copy(alpha = 0.45f)
    Spacer(
        modifier.graphicsLayer().drawWithCache {
            val place = MixPlace(picture, size.width, size.height, density)
            val overview = picture.overview
            val from = place.x(0.0)
            val until = place.x(place.seconds)
            val beats = FloatArray(overview.beats.size) { place.x(overview.beats[it]) }
            val first = overview.from.paths(place, true, density)
            val next = overview.to.paths(place, false, density)
            val comesIn = place.x(overview.to.lateSec)
            val inset = 2.dp.toPx()
            val box = Size((until - from).coerceAtLeast(0f), (size.height - 2 * inset).coerceAtLeast(0f))
            val corner = CornerRadius(8.dp.toPx())
            val thin = 1.dp.toPx()
            onDrawBehind {
                drawRoundRect(window, Offset(from, inset), box, corner)
                for (index in beats.indices) {
                    drawLine(if (index % 4 == 0) bar else beat, Offset(beats[index], inset), Offset(beats[index], size.height - inset), thin)
                }
                val pulled = pull.value

                fun shift(outgoing: Boolean): Float {
                    if (pulled == null || pulled.outgoing != outgoing) return 0f
                    val rate = (if (outgoing) overview.from else overview.to).rate
                    val shift = (-pulled.seen / rate / place.span * place.width).toFloat()
                    return if (shift.isFinite()) shift else 0f
                }
                sound(first, inks, shift(true), 0f, until, heard = true)
                sound(first, inks, shift(true), until, size.width, heard = false)
                sound(next, inks, shift(false), comesIn, size.width, heard = true)
                sound(next, inks, shift(false), 0f, comesIn, heard = false)
            }
        },
    )
}

private fun TransitionOverview.Side.paths(
    place: MixPlace,
    outgoing: Boolean,
    dp: Float,
) = SoundPaths(
    low = bandPath(low, place, outgoing, dp, 0f),
    mid = bandPath(mid, place, outgoing, dp, 0f),
    midEdge = bandPath(mid, place, outgoing, dp, dp),
    high = bandPath(high, place, outgoing, dp, 0f),
)

/** A band mirrored about the song's middle, [more] pixels taller than it is. */
private fun bandPath(
    values: FloatArray,
    place: MixPlace,
    outgoing: Boolean,
    dp: Float,
    more: Float,
): Path {
    val path = Path()
    if (values.isEmpty() || place.width <= 0f) return path
    val middle = place.middle(outgoing)
    val most = (place.lane / 2 - 2 * dp).coerceAtLeast(0f)
    val step = place.width / values.size

    fun tall(index: Int) = values[index].let { if (it.isNaN()) 0f else it.coerceIn(0f, 1f) * most }
    val least = 0.25f * dp
    var index = 0
    while (index < values.size) {
        if (tall(index) < least) {
            index++
            continue
        }
        val first = index
        while (index < values.size && tall(index) >= least) index++
        val last = index - 1
        path.moveTo(first * step, middle - tall(first) - more)
        for (at in first..last) path.lineTo((at + 0.5f) * step, middle - tall(at) - more)
        path.lineTo(index * step, middle - tall(last) - more)
        path.lineTo(index * step, middle + tall(last) + more)
        for (at in last downTo first) path.lineTo((at + 0.5f) * step, middle + tall(at) + more)
        path.lineTo(first * step, middle + tall(first) + more)
        path.close()
    }
    return path
}

/** A song moved by [shift] pixels, as far as it is between [left] and [right]. */
private fun DrawScope.sound(
    paths: SoundPaths,
    inks: MixInks,
    shift: Float,
    left: Float,
    right: Float,
    heard: Boolean,
) {
    val from = left.coerceIn(0f, size.width)
    val until = right.coerceIn(0f, size.width)
    if (until <= from) return
    val seen = if (heard) 1f else UNHEARD
    clipRect(left = from, right = until) {
        translate(left = shift) {
            drawPath(paths.low, inks.low, alpha = seen)
            drawPath(paths.midEdge, inks.midEdge, alpha = seen)
            if (heard) drawPath(paths.mid, inks.mid) // one see-through colour, not two
            drawPath(paths.high, inks.high, alpha = seen)
        }
    }
}

private fun DrawScope.line() = Stroke(STROKE.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

/** One curve as it is planned. */
private class CurvePath(val outgoing: Boolean, val name: String, val color: Color, val path: Path)

@Composable
private fun Curves(
    picture: TransitionPicture,
    inks: MixInks,
    drawnCurve: String?,
    hand: CurveHand?,
    modifier: Modifier,
) {
    val drawn = drawnCurve?.let { shownCurve(it) }
    Spacer(
        modifier.graphicsLayer().drawWithCache {
            val place = MixPlace(picture, size.width, size.height, density)
            val curves =
                listOf(true, false).flatMap { outgoing ->
                    (if (outgoing) picture.overview.from else picture.overview.to).curves.filter { it.heights.isNotEmpty() }.map {
                        CurvePath(outgoing, it.name, inks.curve(it.name, outgoing), curvePath(it, place, outgoing))
                    }
                }
            onDrawBehind {
                val stroke = line()
                for (curve in curves) {
                    // its points are shown instead
                    if (curve.name == drawn && hand?.points(curve.outgoing)?.isNotEmpty() == true) continue
                    drawPath(curve.path, curve.color, style = stroke)
                }
            }
        },
    )
}

private fun curvePath(
    curve: TransitionOverview.Curve,
    place: MixPlace,
    outgoing: Boolean,
): Path {
    val path = Path()
    val from = place.x(0.0)
    val step = (place.x(place.seconds) - from) / (curve.heights.size - 1).coerceAtLeast(1)
    for (index in curve.heights.indices) {
        val x = from + step * index
        val y = place.y(curve.name, outgoing, curve.heights[index].toDouble())
        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    return path
}

/** The curve that is drawn, with its points. */
@Composable
private fun Points(
    picture: TransitionPicture,
    inks: MixInks,
    drawnCurve: String,
    hand: CurveHand,
    selected: CurvePoint?,
    modifier: Modifier,
) {
    val ground = MaterialTheme.colorScheme.surfaceContainerLow
    val bright = MaterialTheme.colorScheme.onSurface
    val curve = shownCurve(drawnCurve)
    Canvas(modifier.graphicsLayer()) {
        val place = MixPlace(picture, size.width, size.height, density)
        val from = place.x(0.0)
        val until = place.x(place.seconds)
        val ring = STROKE.toPx()
        for (outgoing in listOf(true, false)) {
            val points = hand.points(outgoing)
            if (points.isEmpty()) continue
            val color = inks.curve(curve, outgoing).copy(alpha = 1f)
            val path = Path()
            path.moveTo(from, place.y(curve, outgoing, points[0].height))
            for (point in points) path.lineTo(place.x(point.sec), place.y(curve, outgoing, point.height))
            path.lineTo(until, place.y(curve, outgoing, points[points.size - 1].height))
            if (until > from) clipRect(left = from, right = until) { drawPath(path, color, style = line()) }
            val lit = hand.lit(outgoing) ?: selected?.takeIf { it.curve == drawnCurve && it.outgoing == outgoing }?.index
            points.forEachIndexed { index, point ->
                if (point.sec > place.seconds + 0.01) return@forEachIndexed
                val at = Offset(place.x(point.sec), place.y(curve, outgoing, point.height))
                val radius = (if (index == lit) 7.dp else 5.dp).toPx()
                drawCircle(if (index == lit) bright else ground, radius - ring / 2, at)
                drawCircle(color, radius - ring / 2, at, style = Stroke(ring))
            }
        }
    }
}
