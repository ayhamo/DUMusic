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

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** How badly one song's end goes into another's start, guessed without planning the mix; lower is better. */
internal class PairCost(
    /** 9 for a mix on the beat, 20 for playing the song out. */
    val kind: Double,
    /** What orders the pairs of one kind: tempo, key, style, energy, loudness, both sung. Under 2 together. */
    val extra: Double,
) {
    val total get() = kind + extra

    companion object {
        const val PLAY_OUT = 20.0
        const val ON_THE_BEAT = 9.0

        /** The planner stretches a song by this much at most. */
        private const val LARGEST_TEMPO_GAP = 0.12
        private const val STYLE_CLASH = 0.9

        fun of(tail: EdgeSummary, head: EdgeSummary): PairCost {
            val contrast = apart(tail.subBass, head.subBass)
            val gap = tempoGap(tail.bpm, head.bpm)
            val onTheBeat = (contrast == null || contrast < STYLE_CLASH) && gap != null && gap <= LARGEST_TEMPO_GAP
            var extra = if (onTheBeat) 0.5 * gap!! / LARGEST_TEMPO_GAP else 0.0
            if (tail.key != null && head.key != null) harmony(tail.key, head.key)?.let { extra += 0.5 * (1 - it) }
            contrast?.let { extra += 0.4 * min(1.0, it / STYLE_CLASH) }
            apart(tail.energy, head.energy)?.let { extra += 0.3 * min(1.0, it / 1.5) }
            apart(tail.loudness, head.loudness)?.let { extra += 0.3 * min(1.0, it / 12) }
            if (tail.vocal != null && head.vocal != null) extra += 0.35 * mostlySung(tail.vocal) * mostlySung(head.vocal)
            return PairCost(if (onTheBeat) ON_THE_BEAT else PLAY_OUT, extra)
        }

        private fun apart(a: Double?, b: Double?) = if (a == null || b == null) null else abs(a - b)

        private fun mostlySung(share: Double) = (2 * (share - 0.5)).coerceIn(0.0, 1.0)

        /** Half and double time count as the same tempo. */
        private fun tempoGap(a: Double?, b: Double?): Double? {
            if (a == null || b == null || a <= 0 || b <= 0) return null
            var r = b / a
            while (r > 1.5) r /= 2
            while (r < 0.67) r *= 2
            return max(abs(r - 1), abs(1 / r - 1))
        }

        /** 1 for the same key down to 0 for a tritone; null for a key that isn't one. */
        fun harmony(x: CamelotKey, y: CamelotKey): Double? {
            val a = tonic(x) ?: return null
            val b = tonic(y) ?: return null
            val semitones = abs(a - b).let { min(it, 12 - it) }
            if (x.letter == y.letter) return doubleArrayOf(1.0, 0.3, 0.65, 0.4, 0.4, 0.85, 0.0)[semitones]
            return when {
                x.num == y.num -> 0.95 // relative
                semitones == 0 -> 0.7 // parallel
                abs(x.num - y.num) in setOf(1, 11) -> 0.6 // the relative's fifth
                else -> 0.3
            }
        }

        /** The tonic's semitones above C: each Camelot number is a fifth up from the last. */
        private fun tonic(k: CamelotKey): Int? = if (k.num !in 1..12 || k.letter !in "AB") null else (7 * (k.num - if (k.letter == 'B') 8 else 5)).mod(12)
    }
}
