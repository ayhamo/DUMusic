/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.best

import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Automix

/**
 * The order of the coming songs that gives the best transitions (rulebook best-mix.md, rules 2 to 6): a guessed cost
 * for every pair, a path through all songs at once, then the real planner's word on the pairs that ended up side by side.
 * A pair with a saved mix goes before all others.
 */
object BestMix {
    /** [plannable]: there is a full analysis, so the planner can be asked. */
    class Song(val id: String, val summary: SongSummary?, val plannable: Boolean)

    class Result(
        /** Indices into the songs given. */
        val order: List<Int>,
        /** The songs that could be placed: the others kept their place. */
        val sorted: Int,
        val planned: Int,
        val onTheBeat: Int,
        /** The neighbours with a saved mix, the song playing and songs without a summary too. */
        val saved: Int,
    )

    const val MOST_SONGS = 50
    private const val FEWEST_SONGS = 3
    private const val PLANS_PER_SONG = 3

    /** Two copies of one song. */
    private const val SAME_SONG = 1000.0
    private const val PLAN_FAILED = 40.0

    /** So far under every other cost that the search never splits such a pair to save elsewhere (at -1 it did). */
    internal const val SAVED_MIX = -30.0

    /** A drop-in, a muffle or a blend with a warning. */
    private const val LESSER_BLEND = 4.0

    /** Null: too few of [songs] have a summary. [before]: the song playing. [plan]: the planner's cost of a pair. [saved]: whether it has a saved mix. */
    fun sort(songs: List<Song>, before: Song?, plan: ((from: String, to: String) -> Double)?, saved: (from: String, to: String) -> Boolean = { _, _ -> false }): Result? {
        val list = songs.take(MOST_SONGS)
        val known = list.count { it.summary != null }
        if (known < FEWEST_SONGS) return null
        val order = ArrayList<Int>()
        var planned = 0
        var onTheBeat = 0
        var previous = before
        var i = 0
        while (i < list.size) {
            if (list[i].summary == null) {
                previous = list[i]
                order += i++
                continue
            }
            val run = (i until list.size).takeWhile { list[it].summary != null }
            val path = Run(run.map(list::get), previous, plan, saved)
            order += path.order.map { run[it] }
            planned += path.planned
            onTheBeat += path.onTheBeat
            i += run.size
        }
        val inOrder = listOfNotNull(before) + order.map(list::get)
        val mixes = inOrder.zipWithNext().count { (a, b) -> a.id != b.id && saved(a.id, b.id) }
        order += list.size until songs.size
        return Result(order, known, planned, onTheBeat, mixes)
    }

    /** What the planner makes of a pair, as a cost. */
    fun planCost(fromId: String, toId: String, from: ForkV2Analysis, to: ForkV2Analysis): Double {
        val p = ForkV2Automix.planCompared(fromId, toId, from, to, pos = 30.0)
        return when {
            p.style == "loop" -> 0.0
            p.fallback || (p.handoff && !p.segue) -> 20.0
            p.bridge -> 8.0
            p.style == "crossfade" || p.style == "filter" || p.shape == "echo" -> 12.0
            p.style == "blend" -> if (p.shape == null && p.warnings.isNullOrEmpty()) 0.0 else LESSER_BLEND
            else -> 20.0
        }
    }

    /** Songs in a row that may change places, after [before]. */
    private class Run(
        private val songs: List<Song>,
        private val before: Song?,
        plan: ((String, String) -> Double)?,
        private val saved: (String, String) -> Boolean,
    ) {
        private val start = DoubleArray(songs.size) { guess(before, songs[it])?.total ?: 0.0 }
        private val pair = Array(songs.size) { i -> DoubleArray(songs.size) { j -> if (i == j) Double.POSITIVE_INFINITY else guess(songs[i], songs[j])!!.total } }
        private val asked = HashMap<Pair<Int, Int>, Double>()
        var order = Path.shortest(start, pair)
            private set

        init {
            if (plan != null) check(plan)
        }

        val planned get() = asked.size
        val onTheBeat get() = steps().count { asked.getOrElse(it) { PLAN_FAILED } <= LESSER_BLEND }

        /** Neighbours in the path; -1 is the song before the run. */
        private fun steps() = order.indices.map { k -> (if (k > 0) order[k - 1] else -1) to order[k] }

        private fun song(i: Int) = if (i < 0) before else songs[i]

        private fun check(plan: (String, String) -> Double) {
            var left = PLANS_PER_SONG * songs.size
            while (left > 0) {
                val open =
                    steps().filter { step ->
                        val from = song(step.first)
                        val to = songs[step.second]
                        step !in asked && from != null && from.plannable && to.plannable && from.id != to.id && !saved(from.id, to.id)
                    }.take(left)
                if (open.isEmpty()) return
                for (step in open) {
                    val (from, to) = step
                    val a = song(from)!!
                    val cost = runCatching { plan(a.id, songs[to].id) }.getOrDefault(PLAN_FAILED).takeIf { it.isFinite() } ?: PLAN_FAILED
                    asked[step] = cost
                    val total = cost + (guess(a, songs[to])?.extra ?: 0.0)
                    if (from < 0) start[to] = total else pair[from][to] = total
                }
                left -= open.size
                order = Path.shortest(start, pair, order)
            }
        }

        private fun guess(from: Song?, to: Song): PairCost? {
            if (from != null && from.id == to.id) return PairCost(SAME_SONG, 0.0)
            if (from != null && saved(from.id, to.id)) return PairCost(SAVED_MIX, 0.0)
            return PairCost.of(from?.summary?.tail ?: return null, to.summary!!.head)
        }
    }
}

/** A cheap path through all songs. */
internal object Path {
    private const val LONGEST_BLOCK = 3

    /** The nearest song each time (or [from] as it is; a row of saved mixes is entered at its first song), then blocks of up to three songs moved while that helps. */
    fun shortest(start: DoubleArray, pair: Array<DoubleArray>, from: List<Int>? = null): List<Int> {
        var order = from ?: nearest(start, pair)
        var cost = cost(order, start, pair)
        while (true) {
            val better = moves(order).firstOrNull { cost(it, start, pair) + 1e-9 < cost } ?: return order
            order = better
            cost = cost(order, start, pair)
        }
    }

    private fun nearest(start: DoubleArray, pair: Array<DoubleArray>): List<Int> {
        val left = start.indices.toMutableList()
        val order = ArrayList<Int>()
        while (left.isNotEmpty()) {
            val costs = if (order.isEmpty()) start else pair[order.last()]
            var next = left.minBy { costs[it] }
            if (costs[next] != BestMix.SAVED_MIX) {
                // entered halfway, a long row stays split: the moves carry three songs at most
                val seen = mutableSetOf(next)
                while (true) next = left.firstOrNull { it !in seen && pair[it][next] == BestMix.SAVED_MIX }?.also(seen::add) ?: break
            }
            left.remove(next)
            order += next
        }
        return order
    }

    private fun moves(order: List<Int>): Sequence<List<Int>> =
        sequence {
            for (size in 1..minOf(LONGEST_BLOCK, order.size - 1)) {
                for (at in 0..order.size - size) {
                    val rest = order.subList(0, at) + order.subList(at + size, order.size)
                    for (to in 0..rest.size) if (to != at) yield(rest.subList(0, to) + order.subList(at, at + size) + rest.subList(to, rest.size))
                }
            }
        }

    private fun cost(order: List<Int>, start: DoubleArray, pair: Array<DoubleArray>): Double =
        order.zipWithNext { a, b -> pair[a][b] }.sum() + (order.firstOrNull()?.let { start[it] } ?: 0.0)
}
