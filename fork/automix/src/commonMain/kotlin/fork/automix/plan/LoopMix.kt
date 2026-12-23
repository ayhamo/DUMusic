/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

/** The sung-span rules the planner shares with a loop mix. */
object LoopMix {
    /** Ahead of a line's start, and past its end. */
    const val LYRIC_LEAD_SEC = 0.15
    const val LYRIC_TAIL_SEC = 0.35

    /** How long a line without an end is taken to be open. */
    const val LYRIC_OPEN_LINE_SEC = 10.0

    /** Song seconds with a voice in them; past [certainUntil] the end is a guess. */
    data class Span(val start: Double, val end: Double, val certainUntil: Double = end)
}
