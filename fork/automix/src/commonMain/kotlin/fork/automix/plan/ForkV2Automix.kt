/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.concurrent.Volatile

/** Plans one pair the way the players use it: Automix v2's settings, its lead, and the blend's deck schedule. */
object ForkV2Automix {

    /** A plan's earliest mix point after the playhead: the deck's lead plus half a second. */
    const val LATCH_LEAD_SEC = ForkV2Mix.HAND_LEAD + 0.5

    /** Settings for Automix v2 with a phrase length (8 or 16 bars: "Up to N bars"; else Auto). */
    fun settings(phraseBars: Int = 0): ForkV2Planner.Settings {
        val s = ForkV2Planner.Settings()
        s.version = 3
        s.bars = if (phraseBars == 8 || phraseBars == 16) phraseBars else 0
        return s
    }

    /**
     * The blend to play, with the pair's saved pick [ov] (null: none): as [planShown], but refused with an
     * [IllegalStateException] when too little of the playing song is left for it. Played, such a mix would begin after
     * the song's end, with silence before it; the players' own transition runs instead. Also refused for a song followed
     * by itself: the players' own transition, or none, takes it back to its start.
     */
    fun planBlend(
        fromId: String,
        toId: String,
        from: ForkV2Analysis?,
        to: ForkV2Analysis?,
        durationSec: Double,
        pos: Double,
        ov: ForkV2MixOverride?,
        phraseBars: Int = 0,
    ): ForkV2Transition {
        check(fromId != toId) { SAME_SONG }
        val t = planShown(fromId, toId, from, to, durationSec, pos, ov, phraseBars)
        check(t.plan.durationSec > 0 && t.plan.mixOutTrackTime < endOf(fromId, durationSec, ov)) { "too close to the end of the song for a mix" }
        return t
    }

    /**
     * [planBlend] as the players ask for it. A song not analysed yet leaves only a saved mix ([ov]) with its own place or
     * length, played as saved and without beat match ([ForkV2Planner.Plan.unanalysed]); null when there is none.
     */
    fun planPlayed(
        fromId: String,
        toId: String,
        from: ForkV2Analysis?,
        to: ForkV2Analysis?,
        durationSec: Double,
        pos: Double,
        ov: ForkV2MixOverride?,
    ): ForkV2Transition? {
        tellLater(fromId, ov)
        val analysed = from != null && to != null
        if (!analysed && ov == null) return null
        return planBlend(fromId, toId, from, to, durationSec, pos, ov).takeIf { analysed || it.plan.unanalysed }
    }

    const val SAME_SONG = "a song isn't mixed into itself"

    /** Where the music of a song ends when its last part is none; null when it doesn't, or that isn't known. Must answer from memory. */
    @Volatile
    var musicEnd: ((id: String) -> Double?)? = null

    /** Told by [planPlayed], [tellLater] and [noMix]: the playing song when the user placed its mix after [musicEnd], else null. */
    @Volatile
    var mixedLater: ((id: String?) -> Unit)? = null

    /** For a mix of [fromId] with the saved pick [ov] that is played without being planned again. */
    fun tellLater(fromId: String, ov: ForkV2MixOverride?) {
        mixedLater?.invoke(fromId.takeIf { isLater(ov, musicEnd?.invoke(it)) })
    }

    /** The playing song's mix isn't coming after all. */
    fun noMix() {
        mixedLater?.invoke(null)
    }

    private fun isLater(ov: ForkV2MixOverride?, end: Double?) = end != null && (ov?.out?.sec ?: 0.0) >= end - 1

    /** Where song [id], [durationSec] long, ends for a mix. One the user placed later ([ov]) keeps its place. */
    fun endOf(id: String, durationSec: Double, ov: ForkV2MixOverride?): Double {
        val end = musicEnd?.invoke(id) ?: return durationSec
        return if (end > SHORTEST_SEC && end < durationSec && !isLater(ov, end)) end else durationSec
    }

    private const val SHORTEST_SEC = 30.0

    /** Only to look at or compare, never refused: the blend from [from] to [to] with the playhead at [pos]. A song not analysed (null) gets a plain crossfade; a saved loop mix ([ov]) that finds no loop plays as Auto. [history]: whether the mixes heard before count. */
    fun planShown(
        fromId: String,
        toId: String,
        from: ForkV2Analysis?,
        to: ForkV2Analysis?,
        durationSec: Double,
        pos: Double,
        ov: ForkV2MixOverride? = null,
        phraseBars: Int = 0,
        history: Boolean = true,
    ): ForkV2Transition {
        @Suppress("NAME_SHADOWING")
        val durationSec = endOf(fromId, durationSec, ov)
        val s = settings(phraseBars)
        s.history = history
        var noLoop: String? = null
        ForkV2Loop.plan(fromId, toId, from, to, durationSec, pos, ov, s) { noLoop = it }?.let { return it }
        ForkSongSpeed.pair(fromId, toId)?.let { s.speedOut = it[0]; s.speedIn = it[1] }
        val planned = ForkV2Planner.plan(s, fromId, toId, from, to, durationSec, pos, pos + LATCH_LEAD_SEC, ForkV2Sung.liveSung(fromId, toId), ov?.takeUnless { it.loop() })
        val p = kickLocked(planned, fromId, toId, pos).copy()
        noLoop?.let { p.warnings = p.warnings.orEmpty() + it }
        return ForkV2Transition(p, ForkV2Mix.blend(p, fromId, toId, durationSec))
    }

    /** Why these songs can't play a loop mix, wherever the playhead is; null when they can. */
    fun noLoop(fromId: String, toId: String, from: ForkV2Analysis, to: ForkV2Analysis): String? {
        var why: String? = null
        val asked = ForkV2MixOverride().apply { preset = "loop" }
        return if (ForkV2Loop.plan(fromId, toId, from, to, from.durationSec, 0.0, asked, settings()) { why = it } != null) null else why?.removePrefix("no loop mix: ")
    }

    /** A pair's kick lock measured from the decoded audio, or null while it isn't. Must answer from memory. */
    @Volatile
    var kickLock: ((fromId: String, toId: String, plan: ForkV2Planner.Plan, pos: Double) -> ForkV2KickLock.Result?)? = null

    /** [p] with its mix-in moved by the measured kick shift, or [p] itself when there is nothing to move. */
    internal fun kickLocked(p: ForkV2Planner.Plan, fromId: String, toId: String, pos: Double): ForkV2Planner.Plan {
        if (p.fallback || !ForkV2Planner.kickLockAllowed(p) || !(p.beatSec > 0) || !(p.durationSec > 0)) return p
        val k = kickLock?.invoke(fromId, toId, p, pos) ?: return p
        // a cue before the song's first sample can't be played
        if (k.none != null || !k.shift.isFinite() || p.mixInTrackTime + k.shift < 0) return p
        val q = p.copy()
        q.mixInTrackTime += k.shift
        if (p.tools?.cue == true) q.cuesIn = p.cuesIn?.map { c -> c.copyOf().also { it[1] += k.shift } }?.toTypedArray()
        q.kick = k
        return q
    }
}
