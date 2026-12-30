/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.maxrave.domain.fork.TransitionOverview
import com.maxrave.domain.fork.TransitionOverview.Curve
import com.maxrave.domain.fork.TransitionOverview.Line
import com.maxrave.domain.fork.TransitionOverview.Side
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Cues
import fork.automix.plan.ForkV2DrawEditor
import fork.automix.plan.ForkV2Drawing
import fork.automix.plan.ForkV2EditorGeometry
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2Transition
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** Draws what the overview shows: the songs' bands as they are heard, and every curve of the mix. */
internal class OverviewPainter(
    private val planned: ForkV2Transition,
    private val from: ForkV2Analysis?,
    private val to: ForkV2Analysis?,
    private val bands: Bands,
    /** The song second heard at a second from the mix's start; NaN for none. */
    private val songSecond: (out: Boolean, t: Double) -> Double,
) {
    /**
     * [positionSec]: how far the playing song is. [noLoop]: why the songs have no loop mix. [byHand]: whether the user drew a
     * drawing. [drawn]: the user's mix that is shown, with its drawings. [note]: what was changed in it to fit this app's
     * grid. [passed] and [heardFrom]: see [TransitionOverview].
     */
    class Bands(
        val from: SongBands?,
        val to: SongBands?,
        val positionSec: Double,
        val noLoop: String?,
        val byHand: (ForkV2Drawing) -> Boolean,
        val drawn: ForkV2MixOverride?,
        val note: String?,
        val passed: Boolean,
        val heardFrom: Double,
    )

    private val plan = planned.plan
    private val mix = planned.mix
    private val length = plan.durationSec
    private val start = -max(LEAST_AROUND_SEC, AROUND * length)
    private val end = length - start

    fun paint(saved: ForkV2MixOverride?): TransitionOverview {
        val context = ForkV2DrawEditor.ctx(plan, ForkV2EditorGeometry.editorGrid(from, true))
        return TransitionOverview(
            start = start,
            end = end,
            beats = if (plan.style == "crossfade") emptyList() else mix.beats?.map { it - mix.t0 }?.filter { it >= -1e-6 && it <= length + 1e-6 }.orEmpty(),
            from = side(true),
            to = side(false),
            passed = bands.passed,
            placed = saved?.out != null || saved?.`in` != null,
            unit = bands.drawn?.drawings?.values?.firstOrNull()?.unit ?: context.unit,
            lines = if (plan.style == "loop") emptyList() else lines(bands.drawn, context),
            reason = plan.reason?.takeIf { it.isNotEmpty() }?.let(::told),
            warnings = (listOfNotNull(bands.note) + plan.warnings.orEmpty()).map(::told),
            noLoop = bands.noLoop?.let(::told),
            heardFrom = bands.heardFrom,
            buildUp = ForkV2Cues.isRoll(saved?.cuesOut),
            analysed = from != null && to != null,
        )
    }

    private fun lines(saved: ForkV2MixOverride?, context: ForkV2DrawEditor.Ctx) =
        ForkV2MixOverride.LANES.mapNotNull { saved?.drawing(it) }.flatMap { drawing ->
            val byHand = bands.byHand(drawing)
            ForkV2Drawing.KEYS.getValue(drawing.lane).flatMap { key ->
                listOf(true, false).map { out ->
                    Line(key, drawing.lane, out, drawing.points(key, out).map { context.sec(it[0], drawing.unit) to ForkV2DrawEditor.norm(key, it[1]) }, byHand)
                }
            }
        }

    private fun side(out: Boolean): Side {
        val of = if (out) from else to
        val second = if (out) plan.mixOutTrackTime else plan.mixInTrackTime
        val limits = ForkV2EditorGeometry.windowLimits(plan, from, to, ForkV2EditorGeometry.earliestMove(plan, bands.positionSec))
        val (low, mid, high) = sound(out, of)
        val grid = ForkV2EditorGeometry.editorGrid(of, out)
        // a place saved in seconds alone has no bar until it is moved
        val at = bands.drawn?.let { if (out) it.out else it.`in` }?.takeIf { abs(it.sec - second) < SAME_PLACE_SEC }
        val bar = if (at != null) at.bar else grid?.let { ForkV2EditorGeometry.positionOf(second, it, false, false).bar }
        // the speed it plays at, whatever it repeats or skips: a loop's seconds don't add up to it
        val deck = if (out) mix.out else mix.`in`
        val starts = if (out) 0.0 else plan.inDelaySec
        val rate = (deck.unwrappedAt(mix.t0 + length) - deck.unwrappedAt(mix.t0 + starts)) / (length - starts)
        return Side(
            low = low,
            mid = mid,
            high = high,
            curves = curves(out),
            rate = if (rate.isFinite() && rate in 0.25..4.0) rate else 1.0,
            bar = bar?.plus(1),
            firstBar = grid?.downbeatSec ?: 0.0,
            barSec = grid?.let { it.beatSec * 4 } ?: 0.0,
            least = limits.lo(out),
            most = limits.hi(out),
            lateSec = if (out) 0.0 else plan.inDelaySec,
        )
    }

    private fun sound(out: Boolean, of: ForkV2Analysis?): List<FloatArray> {
        val known = if (out) bands.from else bands.to
        val drawn = List(3) { FloatArray(COLUMNS) }
        val curve = of?.loudnessCurve
        val loudest = curve?.values?.maxOrNull() ?: 0.0
        for (i in 0 until COLUMNS) {
            val first = songSecond(out, at(i.toDouble()))
            if (first.isNaN() || first < 0) continue
            if (known == null) {
                val k = if (curve == null) -1 else ((first - curve.start) / curve.step).toInt()
                if (curve != null && k in curve.values.indices) drawn[SongBands.MID][i] = (1 + (curve.values[k] - loudest) / QUIET_DB).coerceIn(0.0, 1.0).toFloat()
                continue
            }
            val column = floor(first * SongBands.FPS).toInt()
            if (column >= known.size) continue
            val last = songSecond(out, at(i + 1.0))
            // where the song jumps back, or stops, the column has only its start
            val until = if (last.isNaN() || last < first) column else max(column, ceil(last * SongBands.FPS).toInt() - 1)
            val held = if (until - column > FARTHEST) column else until
            for (band in 0..2) drawn[band][i] = known.loudest(band, column - HOLD, held + HOLD)
        }
        return drawn
    }

    private fun at(column: Double) = start + (end - start) * column / COLUMNS

    private fun curves(out: Boolean): List<Curve> {
        val deck = if (out) mix.out else mix.`in`
        val volume =
            curve("volume") { at ->
                val heard = if (out) at < mix.out.stopAt else at >= max(mix.t0, mix.`in`.startAt)
                if (!heard) 0.0 else if (out) planned.echoLevel(at)?.toDouble() ?: deck.gain.at(at) else deck.gain.at(at)
            }
        if (plan.style == "loop") return listOf(volume)
        return listOf(volume) +
            listOf(
                1.0 to curve("bass") { ForkV2EditorGeometry.bassHeight(deck.lowDb.at(it), deck.bassBand) },
                1.0 to curve("mid") { ForkV2EditorGeometry.dbHeight(deck.midDb.at(it)) },
                1.0 to curve("high") { ForkV2EditorGeometry.dbHeight(deck.highDb.at(it)) },
                1.0 to curve("lowpass") { ForkV2EditorGeometry.lowpassHeight(deck.lpHz.at(it)) },
                1.0 to curve("highpass") { ForkV2EditorGeometry.highpassHeight(deck.hpHz.at(it)) },
                0.0 to curve("noise") { deck.noise.at(it) },
                0.0 to curve("echo") { deck.echoSend.at(it) },
                0.0 to curve("reverb") { deck.reverbSend.at(it) },
                0.0 to curve("delay") { deck.delaySend.at(it) },
            ).filter { (rest, curve) -> curve.heights.any { abs(it - rest) > 0.01 } }.map { it.second }
    }

    private fun curve(name: String, height: (at: Double) -> Double) =
        Curve(name, FloatArray(POINTS) { shown(height(mix.t0 + length * it / (POINTS - 1))) })

    private companion object {
        /** Two pixels each on the widest card. */
        const val COLUMNS = 360
        const val POINTS = 240
        const val LEAST_AROUND_SEC = 4.0
        const val AROUND = 0.24
        const val QUIET_DB = 36.0
        const val SAME_PLACE_SEC = 0.05

        /** So many columns of a song on each side are heard with one, for a solid shape. */
        const val HOLD = 2

        /** More than this in one column is a jump on, not the song playing. */
        const val FARTHEST = 40
    }
}

/** What the planner says, whose words are fixed, with the name the user knows Automix by. */
internal fun told(text: String): String = text.replace("(v2 stretches", "(Automix stretches").replace("a v2 loop mix", "an Automix loop mix")

/** A height from 0 to 1; one that can't be told is 0. */
internal fun shown(height: Double): Float = if (height.isNaN()) 0f else height.coerceIn(0.0, 1.0).toFloat()
