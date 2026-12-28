/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.maxrave.domain.fork.TransitionPicture
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2EditorGeometry
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2Transition

/** Draws a planned transition as the numbers a picture needs. */
internal class TransitionPainter(private val planned: ForkV2Transition, private val from: ForkV2Analysis?, private val to: ForkV2Analysis?) {
    private val plan = planned.plan
    private val mix = planned.mix
    private val loop = mix.loopPlan
    private val length = plan.durationSec

    /** [saved]: the user's settings now, which a mix that is playing need not have. */
    fun paint(saved: ForkV2MixOverride?, bands: OverviewPainter.Bands) =
        TransitionPicture(
            kind = kind(),
            bars = if (plan.style == "crossfade") 0 else plan.bars,
            fromBpm = loop?.out?.bpm ?: ForkV2EditorGeometry.editorGrid(from, true)?.bpm ?: from?.bpm?.takeIf { it.isFinite() } ?: 0.0,
            toBpm = loop?.`in`?.bpm ?: to?.bpm?.takeIf { it.isFinite() } ?: 0.0,
            seconds = length,
            fromSec = plan.mixOutTrackTime,
            toSec = plan.mixInTrackTime,
            preset = saved?.presetOrAuto() ?: "auto",
            length = saved?.bars ?: 0,
            beatMatch = saved?.beatMatchOf() ?: "auto",
            locked = saved?.lock == true,
            shapes = shapes(saved),
            overview = OverviewPainter(planned, from, to, bands, ::songSecond).paint(saved),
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

    /** The song second heard at [t] seconds from the mix's start; NaN for none. */
    private fun songSecond(out: Boolean, t: Double): Double {
        val deck = if (out) mix.out else mix.`in`
        if (deck.jumps.isNotEmpty()) return if (!out && plan.inDelaySec > 0 && t < plan.inDelaySec) Double.NaN else deck.trackAt(mix.t0 + t)
        if (loop == null) {
            val base = if (out) plan.mixOutTrackTime else plan.mixInTrackTime
            return ForkV2EditorGeometry.songAt(out, t, length, base, if (out) 0.0 else plan.inDelaySec, plan)
        }
        val at = mix.t0 + t
        return if (out) if (at < mix.out.stopAt) mix.out.trackAt(at) else Double.NaN else if (t >= 0) mix.`in`.trackAt(at) else Double.NaN
    }

    private companion object {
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
