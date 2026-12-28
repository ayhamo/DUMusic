/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.maxrave.domain.fork.SongPair
import fork.automix.plan.ForkV2DrawEditor
import fork.automix.plan.ForkV2Drawing
import fork.automix.plan.ForkV2Json
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2OverrideStore
import java.util.concurrent.ConcurrentHashMap

/** What the overview's Undo goes back to, for each pair; gone when the overview closes. */
internal object EditUndo {
    private val steps = ConcurrentHashMap<SongPair, List<ForkV2DrawEditor.Step>>()

    /** The curves of Automix's own that the first change of a pair's curves saved, by lane. */
    private val seeds = ConcurrentHashMap<SongPair, Map<String, String>>()

    fun has(pair: SongPair): Boolean = !steps[pair].isNullOrEmpty()

    /** A drawing on [before] is about to be saved as [after]. */
    fun drawn(pair: SongPair, before: ForkV2MixOverride?, after: ForkV2MixOverride?) =
        add(pair, ForkV2DrawEditor.Step(key(pair), before?.copy(), before?.bars ?: 0, after?.bars ?: 0, placed = ForkV2DrawEditor.placedBy(before, after)))

    /** All of [before] is about to be replaced. */
    fun replaced(pair: SongPair, before: ForkV2MixOverride?) =
        add(pair, ForkV2DrawEditor.Step(key(pair), before?.copy(), before?.bars ?: 0, 0, whole = true))

    fun take(pair: SongPair): ForkV2DrawEditor.Step? {
        val last = steps[pair]?.lastOrNull() ?: return null
        steps[pair] = steps[pair].orEmpty().dropLast(1)
        return last
    }

    fun seeded(pair: SongPair, by: ForkV2MixOverride) {
        seeds[pair] = by.drawings.mapValues { text(it.value) }
    }

    /** Whether the user drew [drawing], rather than Automix. */
    fun byHand(pair: SongPair, drawing: ForkV2Drawing): Boolean = seeds[pair]?.get(drawing.lane) != text(drawing)

    fun clear() {
        steps.clear()
        seeds.clear()
    }

    private fun add(pair: SongPair, step: ForkV2DrawEditor.Step) {
        steps[pair] = (steps[pair].orEmpty() + step).takeLast(ForkV2DrawEditor.UNDO_MAX)
    }

    private fun key(pair: SongPair) = ForkV2OverrideStore.pairKey(pair.from, pair.to)

    private fun text(drawing: ForkV2Drawing) = ForkV2Json.write(drawing.toJson())
}
