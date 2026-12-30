/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Fork: one Automix v2 blend as the players receive it. It holds the ported planner's
 * [plan] and the [mix] built from it ([ForkV2Mix.blend], the extension's crossfade.js
 * scheduling), and answers the only questions a player asks while it plays: what both decks' faders, EQ, cuts and
 * rates are at a mix second ([frameAt]), and when and where the incoming song comes in ([enterAt], [incomingCue]).
 *
 * Why the players read [ForkV2Mix]'s lanes and not [ForkV2Planner.Plan.curves]: the curves are the
 * overview's drawing (a rate step drawn as two points, a crossfade's EQ absent), while the mix's
 * lanes are what the extension's Web Audio graph is told to do, the loudness trim, the outgoing
 * filters' 30 ms ease onto their first value, and a preset's curves fitted to the seconds the mix
 * really has all included. Both are built from the same plan, so they never disagree on a value;
 * the lanes just carry the playing details the drawing leaves out.
 */
class ForkV2Transition internal constructor(
    val plan: ForkV2Planner.Plan,
    val mix: ForkV2Mix,
) {
    /** An Automix v2 glide: both songs change rate every beat, the incoming one ends at x1.0. */
    val glides: Boolean = plan.style == "blend" && plan.glide != null

    /**
     * Automix v2's echo out (editor.md §5), or null. The outgoing fader stays up ([frameAt]): the dry cut
     * and the repeats are the outgoing sink's [fork.automix.dsp.ForkMixShelf]'s, which keeps
     * the beat before the catch and rings it from the blend's start ([ForkMixShelf.echoCatch]).
     */
    val echo: ForkV2Planner.Echo? = if (plan.style == "blend" && plan.shape == "echo") plan.echo else null

    /**
     * How loud the outgoing side is at mix second [t] under an echo out, for what is shown: whole
     * before the catch, then the dry cut or the repeats (each 0.53 of the last), silent after the
     * echo's beats. Null for any other blend.
     */
    fun echoLevel(t: Double): Float? {
        val e = echo ?: return null
        val sec = t - mix.t0
        if (sec < 0) return 1f
        if (!(e.delaySec > 0) || sec >= e.beats * e.delaySec) return 0f
        val wet = e.feedback.pow(floor(sec / e.delaySec))
        return max(mix.out.gain.at(t), wet).toFloat()
    }

    /**
     * Whether this mix sends to the effect returns or plays noise (editor.md §12): the players then run the returns, and
     * the phone fades the decks in their sinks so the sends are taken after the fader and the tails ring on.
     */
    val effects: Boolean = mix.effects

    /**
     * The Looping lane (editor.md §13): A's song seconds that repeat from the mix-out on (its first N beats), 0 for none. A
     * glide plays no loop (its rate steps every beat), nor does the loop mix; with cue jumps the deck plays it ([ForkV2Mix.Deck.jumps]).
     */
    val loopSongSec: Double = if (plan.loopSec > 0 && !glides && plan.style != "loop" && mix.out.jumps.isEmpty()) plan.loopSec else 0.0

    /**
     * [loopSongSec] as the outgoing deck plays it out, at its rate in the mix: a song at its playlist speed plays at it in
     * any style (spotify-mixes.md rule 10, [pace]), else a
     * blend's outRate, else x1. Only a blend's outRate was read before, so a crossfade or filter mix of A at x0.97 looped
     * 3% too long on the PC and drifted off A's beat each repeat (audit 2026-11-26 part 1a #3).
     */
    val loopOutputSec: Double get() = loopSongSec / when {
        ForkSongSpeed.off1(plan.speedOut) && plan.speedOut > 0 -> plan.speedOut
        plan.style == "blend" && plan.outRate > 0 -> plan.outRate
        else -> 1.0
    }

    /** The echo's and the delay's seconds from the window's start, or null (editor.md §12 rule 3). */
    val fxTime: DoubleArray? get() = mix.fxTime

    /** The speed the outgoing song's player runs at (its playlist speed), and the one the incoming song goes on at. */
    val pace: Double get() = if (plan.speedOut > 0 && ForkSongSpeed.off1(plan.speedOut)) plan.speedOut else 1.0
    val incomingPace: Double get() = if (plan.speedIn > 0 && ForkSongSpeed.off1(plan.speedIn)) plan.speedIn else 1.0

    /** The last song second of the incoming song that the mix itself plays. */
    val incomingLast: Double get() = mix.`in`.trackAt(mix.elementAt)

    /** The mix second the incoming song is first heard at. */
    val heardAt: Double = max(mix.t0, mix.`in`.startAt)

    /**
     * The mix second to call the incoming song the playing one: where it is first heard. A loop mix does it at the ramp's
     * middle, or later so that its player, which plays no loop, reaches the loop's end just as the mix lets go of it.
     * One that opens quietly under the playing song's end becomes it once that song fades.
     */
    val enterAt: Double =
        mix.loopPlan?.let { lp ->
            val x = ForkV2Planner.loopSchedule(lp, mix.t0)
            max(mix.t0, min(max(x.handoffAt, x.releaseAt - mix.`in`.loopB), mix.outEnd - ENTER_BEFORE_END_SEC))
        } ?: max(mix.t0 + max(0.0, min(plan.leadSec, plan.durationSec - ENTER_BEFORE_END_SEC)), heardAt)

    /** The incoming song second its own player starts from at [enterAt]: with a cue jump, so that it is in step after it. */
    val incomingCue: Double
        get() = when {
            mix.loopPlan != null -> max(0.0, incomingLast - (mix.elementAt - enterAt))
            mix.`in`.jumps.isNotEmpty() -> max(0.0, incomingLast - (mix.`in`.unwrappedAt(mix.elementAt) - mix.`in`.unwrappedAt(enterAt)))
            else -> mix.`in`.unwrappedAt(enterAt)
        }

    /** The mix second where its window ends, and the mix with it for what is shown. */
    val overAt: Double get() = mix.t0 + plan.durationSec

    /** Both decks at one moment. Hz are the cut-offs [fork.automix.dsp.ForkMixShelf] takes. */
    class Frame {
        var gainOut = 1f
        var gainIn = 0f
        var outLowDb = 0f
        var outHighDb = 0f
        var outLowPassHz = OPEN_HZ
        var outHighPassHz = OFF_HZ
        var inLowDb = 0f
        var inHighDb = 0f
        var inLowPassHz = OPEN_HZ
        var inHighPassHz = OFF_HZ

        /** editor.md §12: each deck's 1 kHz band (dB), its noise (0..1) and its sends to the echo, reverb and delay returns (0..1). */
        var outMidDb = 0f
        var inMidDb = 0f
        var outNoise = 0f
        var inNoise = 0f
        val outSends = FloatArray(3)
        val inSends = FloatArray(3)

        /** Song seconds per mix second on each deck (the listener's own speed not included). */
        var outRate = 1.0
        var inRate = 1.0

        /**
         * Whether [outLowDb] / [inLowDb] are the bass band (editor.md §3 "The bass band", [ForkV2Mix.Deck.bassBand]):
         * -54..+6.02 dB, played on the low shelf plus peaks at 309 and 1475 Hz with [ForkV2MixOverride.bassStages]'s
         * gains. false: the low-shelf gain alone (Auto's swap), as before.
         */
        var outBassBand = false
        var inBassBand = false
    }

    /** Fills [f] with both decks at mix second [t] and returns it. */
    fun frameAt(t: Double, f: Frame): Frame {
        val o = mix.out
        val i = mix.`in`
        f.gainOut = if (echo != null) 1f else o.gain.at(t).toFloat().coerceIn(0f, 4f) // an echo out's fader stays up, see [echo]
        f.gainIn = i.gain.at(t).toFloat().coerceIn(0f, 4f)
        f.outLowDb = o.lowDb.at(t).toFloat()
        f.outHighDb = o.highDb.at(t).toFloat()
        f.outLowPassHz = o.lpHz.at(t).toFloat()
        f.outHighPassHz = o.hpHz.at(t).toFloat()
        f.inLowDb = i.lowDb.at(t).toFloat()
        f.inHighDb = i.highDb.at(t).toFloat()
        f.inLowPassHz = i.lpHz.at(t).toFloat()
        f.inHighPassHz = i.hpHz.at(t).toFloat()
        f.outMidDb = o.midDb.at(t).toFloat()
        f.inMidDb = i.midDb.at(t).toFloat()
        f.outNoise = o.noise.at(t).toFloat()
        f.inNoise = i.noise.at(t).toFloat()
        f.outSends[0] = o.echoSend.at(t).toFloat()
        f.outSends[1] = o.reverbSend.at(t).toFloat()
        f.outSends[2] = o.delaySend.at(t).toFloat()
        f.inSends[0] = i.echoSend.at(t).toFloat()
        f.inSends[1] = i.reverbSend.at(t).toFloat()
        f.inSends[2] = i.delaySend.at(t).toFloat()
        f.outBassBand = o.bassBand
        f.inBassBand = i.bassBand
        f.outRate = if (o.knotT.isEmpty()) 1.0 else o.rateAt(t)
        f.inRate = if (i.knotT.isEmpty()) 1.0 else i.rateAt(t)
        return f
    }

    override fun toString(): String = mix.note ?: plan.toString()

    companion object {
        /** Where the next song becomes the playing one late in a mix, it does this long before the old one is over. */
        private const val ENTER_BEFORE_END_SEC = 1.5

        const val OPEN_HZ = 20000f
        const val OFF_HZ = 20f
    }
}
