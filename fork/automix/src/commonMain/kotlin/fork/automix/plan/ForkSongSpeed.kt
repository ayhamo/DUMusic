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
package fork.automix.plan

import kotlin.concurrent.Volatile
import kotlin.math.abs

/**
 * A song's playlist speed (the extension's spotify-mixes.md rule 10, "How it plays"): a Spotify mix export
 * saves each song's speed in its playlist with the mixes ([ForkV2MixOverride.speedOut], [ForkV2MixOverride.speedIn]).
 * With Automix v2 on, each song plays at it with its pitch kept; a speed the listener set by hand is left alone
 * (then no song speed plays at all). A blend plays A at its speed and B at its own, with no ramp, glide or
 * loop mix, and B stays at its speed after the mix.
 *
 * Each app keeps [on] current (Automix v2 on, its own speed setting at x1) and plays the speeds on its players;
 * the planner reads [pair] for the blend.
 */
object ForkSongSpeed {

    /** Set by the app: Automix on under Automix v2, and the listener's own speed x1. */
    @Volatile
    var on = false

    /** The speed [id] plays at between [prevId] and [nextId] (the queue's neighbours), 1 when none or not [on]. */
    fun of(id: String?, prevId: String?, nextId: String?): Double {
        if (!on || id.isNullOrEmpty()) return 1.0
        return ForkV2MixOverride.songSpeed(id, prevId, nextId) { a, b -> ForkV2OverrideStore.get(a, b) }
    }

    /**
     * The playing song and the one before it ([of]'s prevId), set by each app as it plays (the phone from its
     * queue, the PC when a mix brings a song in), so the planner gives A the same speed the player does.
     */
    @Volatile
    var cameFrom: Pair<String, String?>? = null

    /** The next song and the one after it, so that a blend brings B in at the speed B then keeps. */
    @Volatile
    var goesTo: Pair<String, String?>? = null

    /** Tells where [id] plays, between [before] and [next] with [afterNext] behind them, and returns its speed there. */
    fun playing(before: String?, id: String?, next: String?, afterNext: String?): Double {
        cameFrom = id?.let { it to before }
        goesTo = next?.let { it to afterNext }
        return of(id, before, next)
    }

    /** A blend's speeds, [out, in], or null when both are 1: A's as it plays ([cameFrom]), B's as it goes on ([goesTo]). */
    fun pair(fromId: String, toId: String): DoubleArray? {
        val o = of(fromId, cameFrom?.takeIf { it.first == fromId }?.second, toId)
        val i = of(toId, fromId, goesTo?.takeIf { it.first == toId }?.second)
        return if (off1(o) || off1(i)) doubleArrayOf(o, i) else null
    }

    fun off1(s: Double): Boolean = abs(s - 1) >= 1e-4

    /** Why the loop mix stays off for a pair whose songs play at a playlist speed, or null. */
    fun loopRefusal(fromId: String, toId: String): String? =
        if (pair(fromId, toId) != null) "a song plays at its playlist speed" else null
}
