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

    /** The blend from [from] to [to] with the playhead at [pos]. A song not analysed (null) gets a plain crossfade; a saved loop mix ([ov]) that finds no loop plays as Auto. */
    fun planBlend(
        fromId: String,
        toId: String,
        from: ForkV2Analysis?,
        to: ForkV2Analysis?,
        durationSec: Double,
        pos: Double,
        ov: ForkV2MixOverride? = null,
        phraseBars: Int = 0,
    ): ForkV2Transition {
        val s = settings(phraseBars)
        var noLoop: String? = null
        ForkV2Loop.plan(fromId, toId, from, to, durationSec, pos, ov, s) { noLoop = it }?.let { return it }
        ForkSongSpeed.pair(fromId, toId)?.let { s.speedOut = it[0]; s.speedIn = it[1] }
        val planned = ForkV2Planner.planAuto(s, fromId, toId, from, to, durationSec, pos, pos + LATCH_LEAD_SEC, ForkV2Sung.liveSung(fromId, toId), ov?.takeUnless { it.loop() })
        val p = kickLocked(planned, fromId, toId, pos).copy()
        noLoop?.let { p.warnings = p.warnings.orEmpty() + it }
        return ForkV2Transition(p, ForkV2Mix.blend(p, fromId, toId, durationSec))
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
