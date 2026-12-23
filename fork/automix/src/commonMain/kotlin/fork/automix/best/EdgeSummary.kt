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
package fork.automix.best

import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Planner
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** A Camelot key: 1 to 12, 'A' minor or 'B' major. */
data class CamelotKey(val num: Int, val letter: Char)

/** What a song's first or last half minute is like; null where it isn't known. */
data class EdgeSummary(
    val bpm: Double? = null,
    val key: CamelotKey? = null,
    val subBass: Double? = null,
    /** In LUFS, about. */
    val loudness: Double? = null,
    /** Against the whole song's. */
    val energy: Double? = null,
    /** The share that is sung. */
    val vocal: Double? = null,
)

class SongSummary(val head: EdgeSummary, val tail: EdgeSummary) {
    companion object {
        private const val EDGE_SEC = 30.0
        private const val SUNG = 0.25
        private const val FEWEST_COVERED_SEC = 10.0

        fun of(a: ForkV2Analysis): SongSummary {
            val length = a.durationSec
            val tempo = a.bpm.known()
            return SongSummary(
                head = edge(a, 0.0, min(length, EDGE_SEC), a.headBeats?.bpm?.known() ?: tempo),
                tail = edge(a, max(0.0, length - EDGE_SEC), length, a.tailGrid?.bpm?.known() ?: a.tailBeats?.bpm?.known() ?: tempo),
            )
        }

        private fun edge(a: ForkV2Analysis, from: Double, to: Double, bpm: Double?) =
            EdgeSummary(
                bpm = bpm,
                key = if (a.camelotNum > 0 && a.keyConfidence >= 0.5) CamelotKey(a.camelotNum, a.camelotLetter) else null,
                subBass = a.subBassRatio.takeIf { it.isFinite() },
                loudness = loudness(a, from, to),
                energy = ForkV2Planner.energyShare(a, from, to).known(),
                vocal = sung(a, from, to),
            )

        private fun loudness(a: ForkV2Analysis, from: Double, to: Double): Double? {
            val c = a.loudnessCurve ?: return null
            val powers = c.values.indices.filter { c.start + it * c.step in from..<to }.map { 10.0.pow(c.values[it] / 10) }
            return if (powers.sum() > 0) 10 * log10(powers.average()) - 0.691 else null
        }

        private fun sung(a: ForkV2Analysis, from: Double, to: Double): Double? {
            val heard =
                generateSequence(from) { it + 0.1 }.takeWhile { it < to }.mapNotNull { t ->
                    a.vocals.firstNotNullOfOrNull { w -> w.curve.getOrNull(((t - w.startSec) * w.fps).roundToInt())?.takeIf { it.isFinite() } }
                }.toList()
            return if (heard.size * 0.1 >= FEWEST_COVERED_SEC) heard.count { it >= SUNG }.toDouble() / heard.size else null
        }

        private fun Double.known() = takeIf { it.isFinite() && it > 0 }
    }
}
