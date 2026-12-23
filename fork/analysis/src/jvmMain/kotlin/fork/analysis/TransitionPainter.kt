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
package fork.analysis

import com.maxrave.domain.fork.TransitionPicture
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2EditorGeometry
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2Transition
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** Draws a planned transition as the numbers a picture needs. */
internal class TransitionPainter(private val planned: ForkV2Transition, private val from: ForkV2Analysis, private val to: ForkV2Analysis) {
    private val plan = planned.plan
    private val mix = planned.mix
    private val loop = mix.loopPlan
    private val length = plan.durationSec
    private val around = max(MOST_AROUND_SEC.coerceAtMost(length), LEAST_AROUND_SEC)

    fun paint(saved: ForkV2MixOverride?) =
        TransitionPicture(
            kind = kind(),
            bars = if (plan.style == "crossfade") 0 else plan.bars,
            fromBpm = loop?.out?.bpm ?: from.tailGrid?.bpm ?: 0.0,
            toBpm = loop?.`in`?.bpm ?: to.bpm.takeIf { it.isFinite() } ?: 0.0,
            seconds = length,
            fromSec = plan.mixOutTrackTime,
            toSec = plan.mixInTrackTime,
            start = -around,
            end = length + around,
            from = deck(out = true),
            to = deck(out = false),
            barLines = if (plan.style == "crossfade") emptyList() else mix.beats.orEmpty().filter { it >= mix.t0 - 1e-6 }.filterIndexed { k, _ -> k % 4 == 0 }.map { it - mix.t0 },
            notes = listOfNotNull(plan.reason?.takeIf { it.isNotEmpty() }) + plan.warnings.orEmpty(),
            preset = saved?.presetOrAuto() ?: "auto",
            length = saved?.bars ?: 0,
            beatMatch = saved?.beatMatchOrAuto() ?: "auto",
            edited = saved != null,
            locked = saved?.lock == true,
            shapes = shapes(saved),
        )

    private fun kind() =
        when {
            loop != null -> "loop"
            plan.style == "filter" -> "filter"
            plan.style == "crossfade" -> if (plan.handoff) "handover" else if (plan.bridge) "bridge" else "fade"
            else -> plan.shape?.takeIf { it in SHAPES } ?: if (plan.glide != null) "glide" else "blend"
        }

    private fun shapes(saved: ForkV2MixOverride?): List<TransitionPicture.Choice> {
        val now = ForkV2EditorGeometry.lanesNow(saved)
        return ForkV2MixOverride.LANES.mapIndexed { k, lane -> TransitionPicture.Choice(lane, now[k], NAMES.getValue(lane)) }
    }

    private fun deck(out: Boolean): TransitionPicture.Deck {
        val deck = if (out) mix.out else mix.`in`
        val curve = (if (out) from else to).loudnessCurve
        val loudest = curve?.values?.maxOrNull() ?: 0.0
        val sound = FloatArray(POINTS)
        val volume = FloatArray(POINTS)
        val bass = FloatArray(POINTS)
        for (i in 0 until POINTS) {
            val t = -around + (length + 2 * around) * i / (POINTS - 1)
            val second = songSecond(out, t)
            val k = if (curve == null || second.isNaN()) -1 else ((second - curve.start) / curve.step).toInt()
            if (curve != null && k in curve.values.indices) sound[i] = (1 + (curve.values[k] - loudest) / QUIET_DB).coerceIn(0.0, 1.0).toFloat()
            val at = mix.t0 + t
            val heard = if (out) at < mix.out.stopAt else at >= max(mix.t0, mix.`in`.startAt)
            if (!heard) continue
            volume[i] = (if (out) planned.echoLevel(at)?.toDouble() ?: deck.gain.at(max(at, 0.0)) else deck.gain.at(at)).coerceIn(0.0, 1.0).toFloat()
            // the bass goes with the shelf, or with a high-pass that rises to 200 Hz
            val open = 1 - ln(deck.hpHz.at(at).coerceIn(20.0, 200.0) / 20) / ln(10.0)
            bass[i] = min(open, ForkV2EditorGeometry.bassHeight(deck.lowDb.at(at), deck.bassBand)).toFloat() * volume[i]
        }
        return TransitionPicture.Deck(sound, volume, bass)
    }

    /** The song second heard at [t] seconds from the mix's start; NaN for none. */
    private fun songSecond(out: Boolean, t: Double): Double {
        if (loop == null) {
            val base = if (out) plan.mixOutTrackTime else plan.mixInTrackTime
            return ForkV2EditorGeometry.songAt(out, t, length, base, if (out) 0.0 else plan.inDelaySec, plan)
        }
        val at = mix.t0 + t
        return if (out) if (at < mix.out.stopAt) mix.out.trackAt(at) else Double.NaN else if (t >= 0) mix.`in`.trackAt(at) else Double.NaN
    }

    private companion object {
        const val POINTS = 480
        const val LEAST_AROUND_SEC = 4.0
        const val MOST_AROUND_SEC = 10.0
        const val QUIET_DB = 36.0
        val SHAPES = setOf("dropin", "muffle", "echo")
        val NAMES =
            mapOf(
                "volume" to ForkV2MixOverride.VOLUMES.toList(),
                "eq" to ForkV2MixOverride.EQS.toList(),
                "effect" to ForkV2MixOverride.EFFECTS.toList(),
                "fx" to ForkV2MixOverride.FXS.toList(),
                "looping" to ForkV2MixOverride.LOOPINGS.toList(),
            )
    }
}

private fun DoubleArray?.orEmpty(): List<Double> = this?.toList() ?: emptyList()
