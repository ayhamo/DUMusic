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
package fork.automix.plan

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** The loop mix as the players get it: whole bars of both songs loop while the tempo goes from one song's to the other's. */
object ForkV2Loop {
    /** The loop mix for a pair, or null when a blend plays: nothing to loop, another transition saved, or the blend is better. [refused] is told why a picked one can't play. */
    internal fun plan(
        fromId: String,
        toId: String,
        from: ForkV2Analysis?,
        to: ForkV2Analysis?,
        durationSec: Double,
        pos: Double,
        saved: ForkV2MixOverride?,
        settings: ForkV2Planner.Settings,
        refused: (String) -> Unit,
    ): ForkV2Transition? {
        val picked = saved?.loop() == true
        if (from == null || to == null || (saved != null && !picked)) return null
        val out = ForkV2Planner.asOutgoing(from.copy().also { it.durationSec = durationSec })
        fun no(why: String): ForkV2Transition? {
            if (picked) refused("no loop mix: $why")
            return null
        }
        if (!ForkV2Planner.gridOk(out) || !ForkV2Planner.gridOk(to)) return no("no steady beat")
        val loop = ForkV2Planner.planLoopMix(3, out, loudness(from), to, loudness(to), pos + ForkV2Planner.LOOP_SETUP_SEC, ForkV2Sung.liveLoopSung(fromId, toId)) ?: return no("no steady beat")
        loop.none?.let { return no(it) }
        val blend = ForkV2Planner.plan(settings, fromId, toId, from, to, durationSec, pos, pos + ForkV2Automix.LATCH_LEAD_SEC, ForkV2Sung.liveSung(fromId, toId))
        if (!picked && !ForkV2Planner.loopOrBlend(3, blend, loop).loop) return null
        val plan = blend.copy()
        plan.style = "loop"
        plan.shape = null
        plan.echo = null
        plan.glide = null
        plan.fallback = false
        // what the blend was and why says nothing about the loop
        plan.reason = null
        plan.handoff = false
        plan.bridge = false
        plan.tools = null
        plan.preset = null
        plan.loop = loop
        plan.curves = loop.curves
        plan.mixOutTrackTime = loop.out!!.loopStart
        plan.mixInTrackTime = loop.`in`!!.loopStart
        plan.bars = loop.totalBars
        plan.beatSec = loop.out!!.beatSec
        plan.durationSec = loop.curves!!.durationSec
        return ForkV2Transition(plan, ForkV2Mix.loop(loop, fromId, toId, durationSec, ForkV2Mix.HAND_LEAD))
    }

    /** A song's loudness from its analysis; silent where it wasn't measured, so no loop is found there. */
    private fun loudness(a: ForkV2Analysis) =
        object : ForkV2Planner.Audio {
            private val curve = a.loudnessCurve

            override fun duration() = a.durationSec

            override fun rms(from: Double, to: Double): Double {
                val c = curve ?: return 0.0
                val first = max(0, ceil((from - c.start) / c.step).toInt())
                val end = min(c.values.size, floor((to - c.start) / c.step).toInt())
                if (end <= first) return 0.0
                return sqrt((first until end).sumOf { 10.0.pow(c.values[it] / 10) } / (end - first))
            }
        }
}
