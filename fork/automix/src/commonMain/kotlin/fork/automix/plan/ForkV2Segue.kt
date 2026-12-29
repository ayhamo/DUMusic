/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/**
 * A change as radio does it, for two songs whose beats can't be matched (versions.md "Tempo too far apart" 1b,
 * automix.js segue). The playing song runs to its ending. Once it has dropped [DROP_LU] under its own loudness for good
 * and its last line is sung, the next song starts at full level from its first sound, on the playing one's beat where
 * the quiet allows it; what is left of the playing one fades under it.
 */
internal object ForkV2Segue {
    private const val DROP_LU = 8.0

    /** Where a tail longer than [TAIL_SEC] follows the drop, it is waited for: this far down instead. */
    private const val TAIL_LU = 20.0
    private const val TAIL_SEC = 15.0

    /** Quieter than this under a song's loudness is no sound. */
    private const val SOUND_LU = 35.0
    private const val OVER_SEC = 2.0
    private const val LINE_SEC = 4.0
    private const val LEAD_SEC = 0.03
    private const val SHORTEST_SEC = 0.6
    private const val LONGEST_SEC = 3.0

    /** The most quiet around the change: more would be a hole. */
    private const val QUIET_SEC = 2.0

    /** The file isn't played to its very end. */
    private const val END_SEC = 0.1

    /** The next song's fader is open after this (its lead of [LEAD_SEC] is longer). */
    const val OPEN_SEC = 0.01

    /** The plan, or null where it can't be done: no curves, a length picked, too late, or too much quiet. */
    fun plan(
        s: ForkV2Planner.Settings, cur: ForkV2Analysis, next: ForkV2Analysis, grid: ForkV2Planner.Grid, earliest: Double, reason: String, sung: ForkV2Planner.Sung,
    ): ForkV2Planner.Plan? {
        if (s.pinned > 0 || !hasCurves(cur) || !hasCurves(next)) return null
        val la = ForkV2Planner.wholeOf(cur)?.loudness ?: return null
        val lb = ForkV2Planner.wholeOf(next)?.loudness ?: return null
        if (la.isNaN() || lb.isNaN()) return null
        val end = min(ForkV2Planner.musicEnd(cur).durationSec, cur.durationSec - 0.3)
        // over two seconds: a last hit alone after the music has dropped doesn't count
        fun last(drop: Double): Double {
            var t = end
            while (t > end / 2 && (level(cur, t - 0.4) < la - drop - 4 || level(cur, t - OVER_SEC, OVER_SEC) < la - drop)) t -= 0.1
            return t
        }
        val audible = last(SOUND_LU)
        var out = last(DROP_LU)
        if (audible - out > TAIL_SEC) out = last(TAIL_LU)
        val until = min(audible, out + LINE_SEC)
        while (out < until && ForkV2Planner.voiceRisk(cur, out, out + 0.4, sung.out) >= ForkV2Planner.SWAP_SINGING) out += 0.1
        if (out < earliest) return null

        var from = 0.0
        while (from < 20 && level(next, from) < lb - SOUND_LU) from += 0.1
        // [level] looks 0.4 s ahead: on to the 0.1 s the first sound is in, which is what has to land on the beat
        val head = next.loudnessCurve!!
        var first = from
        while (first < from + 0.4 && (head.values.getOrNull(jround((first - head.start) / head.step).toInt()) ?: 0.0).toDouble() < lb - SOUND_LU) first += 0.1
        val inAt = max(0.0, first - LEAD_SEC)
        var full = from
        while (full < from + 60 && level(next, full, OVER_SEC) < lb - DROP_LU) full += 0.1
        if (full - from > QUIET_SEC) return null

        var quietOut = 0.0
        var quietIn = 0.0
        while (quietOut < 60 && level(cur, out - quietOut - 0.4) < la - DROP_LU) quietOut += 0.1
        while (quietIn < 60 && level(next, from + quietIn) < lb - DROP_LU) quietIn += 0.1
        if (quietOut + quietIn > QUIET_SEC) return null

        if (grid.beatSec > 0) {
            // the playing song's beats, counted on past its ending
            val beats = (out + first - inAt - grid.downbeatSec) / grid.beatSec
            val wait = (ceil(beats - 0.05) - beats) * grid.beatSec
            if (quietOut + wait + quietIn <= QUIET_SEC && out + wait <= cur.durationSec - END_SEC - SHORTEST_SEC) out += wait
        }
        val length = ForkV2Planner.clamp(audible - out, SHORTEST_SEC, LONGEST_SEC)
        val mixOut = min(out, cur.durationSec - END_SEC - length)
        if (mixOut < earliest) return null
        return ForkV2Planner.Plan().apply {
            style = "crossfade"
            handoff = true
            segue = true
            this.reason = "$reason, so the next song starts as this one's ending fades"
            mixOutTrackTime = mixOut
            durationSec = length
            mixInTrackTime = inAt
            rate = 1.0
        }
    }

    private fun hasCurves(a: ForkV2Analysis) = a.loudnessCurve?.values?.isNotEmpty() == true && a.bassCurve?.values?.isNotEmpty() == true

    /** The loudness over [len] seconds from [t]. */
    private fun level(a: ForkV2Analysis, t: Double, len: Double = 0.4): Double {
        val m = ForkV2Planner.ampMean(a, t, t + len)
        return if (m > 0) 20 * log10(m) - 0.691 else -99.0
    }
}
