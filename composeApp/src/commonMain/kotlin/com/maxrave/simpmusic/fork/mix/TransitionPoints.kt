/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.maxrave.domain.fork.DrawingChange
import com.maxrave.domain.fork.MoveHeld
import com.maxrave.domain.fork.TransitionPicture
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** A point of a drawn curve: [index] is its place in the curve's points. */
internal data class CurvePoint(val curve: String, val outgoing: Boolean, val index: Int)

/** Seconds from the mix's start, and a height from 0 to 1. */
internal data class MixPoint(val sec: Double, val height: Double)

/** More points than this a curve can't have. */
internal const val MOST_POINTS = 128

/** Closer than this, two points are at one place: a step. */
private const val SAME = 1e-3

/** How far from the finger's path a line may be, as a share of its height. */
private const val PEN = 0.025

private fun same(one: Double, other: Double) = abs(one - other) < SAME

private fun Double.orZero() = if (isFinite()) this else 0.0

/** The mix's window in pixels of a drawing [width] wide. */
internal fun windowOnScreen(
    picture: TransitionPicture,
    width: Float,
): ClosedFloatingPointRange<Float> {
    val place = MixPlace(picture, width, 0f, 1f)
    val from = place.x(0.0).coerceIn(0f, place.width)
    return from..place.x(place.seconds).coerceIn(from, place.width)
}

/** Where seconds and heights are in a drawing of this size; [dp] is how many pixels one is. */
internal class MixPlace(
    picture: TransitionPicture,
    width: Float,
    height: Float,
    private val dp: Float,
) {
    val width = if (width.isFinite()) width.coerceAtLeast(0f) else 0f
    val seconds = picture.seconds.orZero().coerceAtLeast(0.0)
    private val start = picture.overview.start.orZero()
    val span = (picture.overview.end - start).orZero().coerceAtLeast(1e-6)
    private val gap = 10 * dp

    /** How high the half of one song is. */
    val lane = ((height - 3 * gap) / 2).coerceAtLeast(dp)

    fun x(sec: Double): Float = ((sec.orZero() - start) / span * width).toFloat()

    fun sec(x: Float): Double = start + x / width.coerceAtLeast(1f) * span

    fun top(outgoing: Boolean): Float = if (outgoing) gap else 2 * gap + lane

    fun middle(outgoing: Boolean): Float = top(outgoing) + lane / 2

    private fun highest(
        curve: String,
        outgoing: Boolean,
    ) = top(outgoing) + (if (curve == "volume") 3 else 2) * dp

    private fun range(curve: String) = (lane - (if (curve == "volume") 4 else 6) * dp).coerceAtLeast(dp)

    fun y(
        curve: String,
        outgoing: Boolean,
        height: Double,
    ): Float = highest(curve, outgoing) + ((1 - height.orZero()) * range(curve)).toFloat()

    /** The second and the height at [at]. */
    fun point(
        curve: String,
        outgoing: Boolean,
        at: Offset,
    ) = MixPoint(sec(at.x), (1.0 - (at.y - highest(curve, outgoing)) / range(curve)).coerceIn(0.0, 1.0))
}

/** What a drawing's own name for a curve is called among a song's curves. */
internal fun shownCurve(drawn: String): String =
    when (drawn) {
        "gain" -> "volume"
        "bassDb" -> "bass"
        "midDb" -> "mid"
        "highDb" -> "high"
        "lowpassHz" -> "lowpass"
        "highpassHz" -> "highpass"
        "echoSend" -> "echo"
        "reverbSend" -> "reverb"
        "delaySend" -> "delay"
        else -> drawn
    }

/**
 * A song being dragged. [by]: the song seconds it goes on when it is let go; [seen]: the same as far as it is dragged,
 * between the beats too; [held]: why it can't go as far as that.
 */
internal data class Pull(val outgoing: Boolean, val by: Double, val seen: Double, val held: MoveHeld?)

/** Whether a dragged song lands on whole beats: where the mix has both songs in time. */
private fun snaps(picture: TransitionPicture) = picture.beatMatch != "off" && picture.kind !in setOf("fade", "handover", "bridge")

/** What dragging a song by [bySec] song seconds makes of it. It goes by whole beats from where it was, so a nudge stays. */
internal fun pulled(
    picture: TransitionPicture,
    outgoing: Boolean,
    bySec: Double,
): Pull {
    val song = if (outgoing) picture.overview.from else picture.overview.to
    val now = if (outgoing) picture.fromSec else picture.toSec
    val bpm = if (outgoing) picture.fromBpm else picture.toBpm
    val want = bySec.orZero()
    // already outside, it may come back but not go further
    val least = min((song.least - now).orZero(), 0.0)
    val most = max((song.most - now).orZero(), 0.0)
    val seen = want.coerceIn(least, most)
    val step = if (snaps(picture) && bpm.isFinite() && bpm > 0) 60 / bpm else 0.01
    var by = floor(seen / step + 0.5) * step
    if (by < least - 1e-6) by += step else if (by > most + 1e-6) by -= step
    if (by < least - 1e-6 || by > most + 1e-6) by = 0.0 // no step fits
    val held =
        when {
            want < least - 0.01 -> if (outgoing) MoveHeld.PLAYED_ALREADY else MoveHeld.STARTS_THERE
            want > most + 0.01 -> if (outgoing) MoveHeld.ENDS_BEFORE_FIRST else MoveHeld.ENDS_BEFORE_NEXT
            else -> null
        }
    return Pull(outgoing, by, seen, held)
}

/** The very top and bottom catch what is near them. */
private fun snappedHeight(height: Double) =
    when {
        height < 0.04 -> 0.0
        height > 0.96 -> 1.0
        else -> height
    }

/** What a point snaps to: quarters of the mix's beats, or 10 ms where it has none, and the very top and bottom. */
internal fun snapped(
    picture: TransitionPicture,
    at: MixPoint,
): MixPoint {
    val seconds = picture.seconds.orZero().coerceAtLeast(0.0)
    val beats = picture.overview.beats
    val inside = at.sec.orZero().coerceIn(0.0, seconds)
    val sec =
        if (picture.overview.unit == "sec" || beats.size < 2) {
            floor(inside * 100 + 0.5) / 100
        } else {
            // past the last beat the mix goes on as before it
            val next = beats.indexOfFirst { it > inside }.let { if (it < 0) beats.size else it }
            val first = next.coerceIn(1, beats.size - 1) - 1
            val long = beats[first + 1] - beats[first]
            if (long > 0) beats[first] + floor((inside - beats[first]) / long * 4 + 0.5) / 4 * long else inside
        }
    return MixPoint(sec.coerceIn(0.0, seconds), snappedHeight(at.height))
}

/** [points] with a new one, and which it is. Null when it would be the third at one place. */
internal fun added(
    points: List<MixPoint>,
    new: MixPoint,
): Pair<List<MixPoint>, Int>? {
    if (points.count { same(it.sec, new.sec) } > 1) return null
    val index = points.indexOfFirst { it.sec > new.sec && !same(it.sec, new.sec) }.let { if (it < 0) points.size else it }
    return points.toMutableList().apply { add(index, new) } to index
}

/** Whether a point is where the line starts or ends, at the edge of the mix. */
internal fun atEdge(
    point: MixPoint,
    seconds: Double,
) = point.sec < SAME || point.sec >= seconds - 0.01

/**
 * [points] with one of them moved, and which it is now. Those it passes give way; as this starts from how they were, they
 * are back when it comes back.
 */
internal fun moved(
    points: List<MixPoint>,
    index: Int,
    to: MixPoint,
): Pair<List<MixPoint>, Int> {
    val was = points[index].sec

    fun twin(at: Int) = points.getOrNull(at)?.let { same(it.sec, was) } == true
    // the other end of a step holds it on its side
    val held = (to.sec < was && twin(index - 1)) || (to.sec > was && twin(index + 1))
    val new = if (held) to.copy(sec = was) else to

    fun here(it: MixPoint) = same(it.sec, new.sec)
    val left = points.subList(0, index).filterTo(mutableListOf()) { it.sec < new.sec || here(it) }
    val right = points.subList(index + 1, points.size).filterTo(mutableListOf()) { it.sec > new.sec || here(it) }
    // never a third at one place
    while (left.size > 1 && here(left[left.size - 2])) left.removeAt(left.size - 1)
    while (right.size > 1 && here(right[1])) right.removeAt(0)
    if (left.isNotEmpty() && here(left[left.size - 1]) && right.isNotEmpty() && here(right[0])) {
        if (new.sec < was) left.removeAt(left.size - 1) else right.removeAt(0)
    }
    return (left + new + right) to left.size
}

/** How high the line is at a second; null where there is none. */
internal fun heightAt(
    points: List<MixPoint>,
    sec: Double,
): Double? {
    val next = points.indexOfFirst { it.sec >= sec }
    if (next < 0) return points.lastOrNull()?.height
    if (next == 0) return points[0].height
    val before = points[next - 1]
    val after = points[next]
    val share = (sec - before.sec) / (after.sec - before.sec).coerceAtLeast(1e-9)
    return before.height + (after.height - before.height) * share
}

/** What the finger drew without letting go. Over what it drew before, the newest pass counts. */
internal class Pen {
    private val path = mutableListOf<MixPoint>()
    private var last: Double? = null

    fun to(at: MixPoint) {
        val before = last ?: at.sec
        val low = min(before, at.sec)
        val high = max(before, at.sec)
        path.removeAll { it.sec in low..high && !(same(it.sec, before) && !same(it.sec, at.sec)) }
        val index = path.indexOfFirst { it.sec > at.sec }
        path.add(if (index < 0) path.size else index, at)
        last = at.sec
    }

    /** [points] with what was drawn in the place of those under it. */
    fun over(points: List<MixPoint>): List<MixPoint> {
        val first = path.firstOrNull() ?: return points
        val end = path[path.size - 1]
        return points.filter { it.sec < first.sec && !same(it.sec, first.sec) } +
            fewer(path) +
            points.filter { it.sec > end.sec && !same(it.sec, end.sec) }
    }
}

/** As few of the points as draw the same line, by Ramer, Douglas and Peucker. */
private fun fewer(path: List<MixPoint>): List<MixPoint> {
    if (path.size < 3) return path.toList()
    val least = 1e-6 * (path[path.size - 1].sec - path[0].sec).coerceAtLeast(1e-6)
    val keep = BooleanArray(path.size)
    keep[0] = true
    keep[path.size - 1] = true
    val spans = mutableListOf(0 to path.size - 1)
    while (spans.isNotEmpty()) {
        val (from, to) = spans.removeAt(spans.size - 1)
        val a = path[from]
        val b = path[to]
        var farthest = -1
        var most = PEN
        for (at in from + 1 until to) {
            val share = (path[at].sec - a.sec) / (b.sec - a.sec).coerceAtLeast(least)
            val off = abs(path[at].height - (a.height + (b.height - a.height) * share))
            if (off > most) {
                most = off
                farthest = at
            }
        }
        if (farthest >= 0) {
            keep[farthest] = true
            spans += from to farthest
            spans += farthest to to
        }
    }
    return path.filterIndexed { index, _ -> keep[index] }
}

/** The curve [line] of [picture] under the finger. What it did stays shown until the next picture has it so. */
internal class CurveHand(
    private val picture: TransitionPicture,
    private val line: String,
) {
    /** [lit]: the point that is held. */
    private class Draft(val points: List<MixPoint>, val lit: Int?)

    private sealed interface Held {
        val outgoing: Boolean
        val base: List<MixPoint>
        val from: Offset

        /** [base]: the line as it was when the point was taken; [new]: made by this very press. */
        class Point(
            override val outgoing: Boolean,
            override val base: List<MixPoint>,
            override val from: Offset,
            val index: Int,
            val new: Boolean,
        ) : Held

        class Free(
            override val outgoing: Boolean,
            override val base: List<MixPoint>,
            override val from: Offset,
            val start: MixPoint,
        ) : Held {
            val pen = Pen()
        }
    }

    /** What is to be done when the finger is lifted. */
    class Done(val select: CurvePoint?, val line: DrawingChange.Line?)

    private val curve = shownCurve(line)
    private val saved =
        listOf(true, false).map { outgoing ->
            val drawn = picture.overview.lines.firstOrNull { it.curve == line && it.outgoing == outgoing }
            drawn?.points.orEmpty().map { (sec, height) -> MixPoint(sec.orZero(), height.orZero()) }
        }
    private var ofFirst by mutableStateOf<Draft?>(null)
    private var ofNext by mutableStateOf<Draft?>(null)
    private var held: Held? = null
    private var dragging = false

    private fun draft(outgoing: Boolean) = if (outgoing) ofFirst else ofNext

    private fun put(
        outgoing: Boolean,
        draft: Draft?,
    ) {
        if (outgoing) ofFirst = draft else ofNext = draft
    }

    /** The line of a song as it is shown. */
    fun points(outgoing: Boolean): List<MixPoint> = draft(outgoing)?.points ?: saved[if (outgoing) 0 else 1]

    fun lit(outgoing: Boolean): Int? = draft(outgoing)?.lit

    /** Forgets what isn't saved, unless the finger is on it. */
    fun forget() {
        if (held != null) return
        ofFirst = null
        ofNext = null
    }

    fun letGo() {
        held = null
        forget()
    }

    /** The nearest point no further than [reach] from [at]. */
    private fun caught(
        place: MixPlace,
        at: Offset,
        reach: Float,
    ): Pair<Boolean, Int>? {
        var nearest: Pair<Boolean, Int>? = null
        var least = reach
        for (outgoing in listOf(true, false)) {
            points(outgoing).forEachIndexed { index, point ->
                val away = (Offset(place.x(point.sec), place.y(curve, outgoing, point.height)) - at).getDistance()
                if (away <= least && point.sec <= place.seconds + 0.01) {
                    least = away
                    nearest = outgoing to index
                }
            }
        }
        return nearest
    }

    /**
     * Takes the point there or, on the line, a new one; elsewhere the finger draws. False when there is nothing to take.
     * [reach] and [near]: how far a point and the line can be caught from.
     */
    fun press(
        place: MixPlace,
        at: Offset,
        reach: Float,
        near: Float,
    ): Boolean {
        held = null
        dragging = false
        caught(place, at, reach)?.let { (outgoing, index) ->
            val points = points(outgoing)
            held = Held.Point(outgoing, points, at, index, new = false)
            put(outgoing, Draft(points, index))
            return true
        }
        val sec = place.sec(at.x)
        if (sec < 0 || sec > place.seconds) return false
        val outgoing = at.y < place.middle(true) + (place.middle(false) - place.middle(true)) / 2
        val base = points(outgoing)
        val start = place.point(curve, outgoing, at)
        val high = heightAt(base, sec)
        if (high == null || abs(place.y(curve, outgoing, high) - at.y) > near) {
            held = Held.Free(outgoing, base, at, start)
            return true
        }
        val (points, index) = added(base, snapped(picture, start)) ?: return false
        held = Held.Point(outgoing, points, at, index, new = true)
        put(outgoing, Draft(points, index))
        return true
    }

    /** [still]: a press that goes no further is a tap. */
    fun drag(
        place: MixPlace,
        at: Offset,
        still: Float,
    ) {
        val held = held ?: return
        val first = !dragging
        if (first && (at - held.from).getDistance() < still) return
        dragging = true
        when (held) {
            is Held.Point -> {
                val base = held.base[held.index]
                // the point keeps its distance from the finger
                val spot = Offset(place.x(base.sec), place.y(curve, held.outgoing, base.height)) + (at - held.from)
                val to = snapped(picture, place.point(curve, held.outgoing, spot))
                val (points, index) = moved(held.base, held.index, if (atEdge(base, place.seconds)) to.copy(sec = base.sec) else to)
                put(held.outgoing, Draft(points, index))
            }
            is Held.Free -> {
                // only the very top and bottom draw the line to them
                fun inside(point: MixPoint) = MixPoint(point.sec.coerceIn(0.0, place.seconds), snappedHeight(point.height))
                if (first) held.pen.to(inside(held.start))
                held.pen.to(inside(place.point(curve, held.outgoing, at)))
                put(held.outgoing, Draft(held.pen.over(held.base), null))
            }
        }
    }

    fun release(): Done? {
        val held = held ?: return null
        this.held = null
        val outgoing = held.outgoing
        if (held is Held.Free && !dragging) {
            val (points, index) = added(held.base, snapped(picture, held.start)) ?: return Done(null, null)
            put(outgoing, Draft(points, index))
        }
        val draft = draft(outgoing) ?: return null
        val changed = held !is Held.Point || held.new || draft.points != held.base
        // more points than a line can have: it goes back, and whoever is told refuses it
        val full = draft.points.size > MOST_POINTS
        put(outgoing, if (full) null else Draft(draft.points, null))
        return Done(
            select = draft.lit?.takeIf { !full }?.let { CurvePoint(line, outgoing, it) },
            line = if (changed) DrawingChange.Line(line, outgoing, draft.points.map { it.sec to it.height }) else null,
        )
    }
}
