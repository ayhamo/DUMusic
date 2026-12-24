/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.mix

import fork.automix.plan.ForkV2Mix
import fork.automix.plan.ForkV2Transition
import kotlin.math.max
import kotlin.math.min

/** A stretch of one of a mix's songs, in its seconds, to be in memory before the mix starts. */
class SongPart(val outgoing: Boolean, val from: Double, val to: Double) {
    /** Room for it, with a decoder's last block. */
    val seconds: Double get() = to - from + 2
}

/** A [SongPart] and where it is decoded to. */
class DecodedPart(val part: SongPart, val song: IncomingSong) {
    val ready: Boolean get() = song.decodedTo >= part.to || song.complete
}

/**
 * What a mix needs decoded ahead. Without cue jumps that is the incoming song from its mix-in to the hand-over. A jump
 * can go anywhere: far back or on in the incoming song, or to a place of the outgoing one that its player has passed or
 * not reached. Each such place is a part of its own, so what lies between is never held.
 */
class SongParts(plan: ForkV2Transition) {
    /** The incoming song's part its own player takes over from. */
    val incoming: SongPart

    /** The places only the jumps go to. */
    val others: List<SongPart>

    init {
        val mix = plan.mix
        val start = max(mix.t0, mix.`in`.startAt)
        val last = plan.incomingLast
        val into =
            if (mix.`in`.jumps.isEmpty()) {
                listOf(Stretch(mix.`in`.trackAt(start), last))
            } else {
                stretches(mix.`in`, start, mix.elementAt)
            }
        val end = Stretch(into.last().from - OnePlayerMixer.PRE_ROLL_SEC, last + OnePlayerMixer.HAND_OVER_ROOM_SEC)
        val parts = joined(into.dropLast(1).map(::padded) + end)
        val main = parts.first { end.from >= it.from && end.to <= it.to }
        incoming = part(false, main)
        val out = stretches(mix.out, mix.t0, mix.out.stopAt)
        val away = if (mix.out.jumps.isEmpty() || passing(out)) emptyList() else joined(out.takeLast(mix.out.jumps.count { it.at < mix.out.stopAt }).map(::padded))
        others = (parts - main).map { part(false, it) } + away.map { part(true, it) }
    }

    val seconds: Double get() = incoming.seconds + others.sumOf { it.seconds }

    private data class Stretch(val from: Double, val to: Double)

    private fun part(outgoing: Boolean, s: Stretch) = SongPart(outgoing, max(0.0, s.from), s.to)

    private fun padded(s: Stretch) = Stretch(s.from - OnePlayerMixer.PRE_ROLL_SEC, s.to + OnePlayerMixer.PRE_ROLL_SEC)

    /** The song seconds [deck] plays from mix second [start] to [end]: up to its first jump, then from each one. */
    private fun stretches(deck: ForkV2Mix.Deck, start: Double, end: Double): List<Stretch> {
        val jumps = deck.jumps.filter { it.at < end }
        fun run(from: Double, to: Double) = deck.unwrappedAt(to) - deck.unwrappedAt(from)
        val before = deck.unwrappedAt(start).let { Stretch(it, it + run(start, max(start, jumps.firstOrNull()?.at ?: end))) }
        return listOf(before) +
            jumps.mapIndexed { i, j ->
                val length = run(j.at, jumps.getOrNull(i + 1)?.at ?: end)
                Stretch(j.song, j.song + if (j.loop > 0) min(length, j.loop) else length)
            }
    }

    /** Whether every jump stays with what the outgoing song's player has just played, as a rolled beat does. */
    private fun passing(out: List<Stretch>): Boolean {
        var heard = out.first().to
        for (s in out.drop(1)) {
            if (s.from < max(out.first().from, heard - KEPT_SEC) || s.from > heard + AHEAD_SEC) return false
            heard = max(heard, s.to)
        }
        return true
    }

    /** In song order, with what is near or overlaps made one. */
    private fun joined(all: List<Stretch>): List<Stretch> {
        val r = ArrayList<Stretch>()
        for (s in all.sortedBy { it.from }) {
            val before = r.lastOrNull()
            if (before != null && s.from <= before.to + NEAR_SEC) r[r.lastIndex] = Stretch(before.from, max(before.to, s.to)) else r += s
        }
        return r
    }

    companion object {
        /** What the mixer keeps of the outgoing song behind it, a loop's length not counted. */
        const val KEPT_SEC = 1.5
        private const val AHEAD_SEC = 0.1
        private const val NEAR_SEC = 3.0
    }
}
