/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * A saved mix's cue jumps (mix-file.md rule 2 `cues`, editor.md §7 "The build-up"): how they are kept, played and
 * edited. A port of automix.js normalizeCues, isRoll, rollFits, rollEdit and plan's cue part, and of
 * automix-overview.js autoLanes. A jump is [t, s] or [t, s, l]: at mix second t the song plays from its second s, with l
 * that many of its seconds again and again until the next jump. The next song's may be [t, s, l or 0, speed]: it plays at
 * that speed from there on, until a later jump with its own.
 */
object ForkV2Cues {
    const val NO_ROLL = "the saved build-up doesn't fit here any more: Auto's mix instead"
    private const val MOST = 16
    private const val APART_SEC = 0.05
    private const val LAST_AT_SEC = 120.0
    private const val LAST_SONG_SEC = 3600.0
    private val LOOP_SEC = 0.05..16.0
    private val SPEED = 0.5..2.0
    private val LENGTHS = setOf(2, 4, 8, 16, 32)

    /** As saved: valid, in time order and apart; null for none. Only the playing song's last one ([out]) may loop. */
    fun normalize(list: List<DoubleArray>?, out: Boolean): Array<DoubleArray>? {
        val first = if (out) 0.0 else APART_SEC
        val all =
            list.orEmpty().filter { it.size >= 2 && it[0] >= first && it[0] <= LAST_AT_SEC && it[1] >= 0 && it[1] <= LAST_SONG_SEC }
                .map { q ->
                    val loop = if (q.size > 2 && q[2] in LOOP_SEC) r3(q[2]) else 0.0
                    val speed = if (!out && speedOf(q) in SPEED) jround(q[3] * 1e4) / 1e4 else 0.0
                    if (speed > 0) doubleArrayOf(r3(q[0]), r3(q[1]), loop, speed) else if (loop > 0) doubleArrayOf(r3(q[0]), r3(q[1]), loop) else doubleArrayOf(r3(q[0]), r3(q[1]))
                }
                .sortedBy { it[0] }
        val kept = all.filterIndexed { i, q -> i == 0 || q[0] - all[i - 1][0] >= APART_SEC }.take(MOST)
        return if (kept.isEmpty()) null else if (out) kept.toTypedArray() else lastPlaysOn(kept)
    }

    internal fun fromJson(json: Any?): List<DoubleArray>? =
        (json as? List<*>)?.mapNotNull { q ->
            (q as? List<*>)?.takeIf { it.size >= 2 }?.let { v -> DoubleArray(min(v.size, 4)) { (v[it] as? Number)?.toDouble() ?: Double.NaN } }
        }

    /** The speed a jump sets, 0 for none. */
    internal fun speedOf(cue: DoubleArray): Double = if (cue.size > 3) cue[3] else 0.0

    internal fun toJson(cues: Array<DoubleArray>): List<Any?> = cues.map { it.toList() }

    /** "0.5 s: B 145.8 s looping 1.714 s, 13 s: B 37 s", for a list of changes. */
    internal fun text(cues: Array<DoubleArray>?, song: String): String =
        cues?.joinToString(", ") { q -> "${forkV2Js(q[0])} s: $song ${forkV2Js(q[1])} s" + (if (q.size > 2 && q[2] > 0) " looping ${forkV2Js(q[2])} s" else "") + if (speedOf(q) > 0) " at x${forkV2Js(q[3])}" else "" } ?: "none"

    /** The build-up's roll among the playing song's jumps: one spot again and again, each loop half the one before. */
    fun isRoll(cues: Array<DoubleArray>?): Boolean =
        cues != null && cues.size > 1 &&
            cues.withIndex().all { (i, q) ->
                q.size > 2 && q[2] > 0 && abs(q[1] - cues[0][1]) < 0.005 && (i == 0 || abs(q[2] * 2 - cues[i - 1][2]) < 0.005)
            }

    private fun played(p: ForkV2Planner.Plan) =
        !p.fallback && !p.handoff && !p.bridge && p.shape == null && p.glide == null && (p.style == "blend" || p.style == "crossfade")

    /** Whether a saved roll still plays as saved on [p]: from its own mix-out, its last repeats ending with the window. */
    internal fun rollFits(ov: ForkV2MixOverride, p: ForkV2Planner.Plan): Boolean {
        if (!played(p)) return false
        val c = ov.cuesOut!!
        ov.out?.sec?.let { if (it.isFinite() && abs(p.mixOutTrackTime - it) > 0.05) return false }
        val last = c[c.size - 1][0]
        return abs(last + (last - c[c.size - 2][0]) - p.durationSec) < 0.1
    }

    /** [ov] with the pair given back to Auto: no roll, window, lanes or preset. */
    internal fun withoutRoll(ov: ForkV2MixOverride): ForkV2MixOverride = ov.copy().also(::toAuto)

    private fun toAuto(ov: ForkV2MixOverride) {
        ov.cuesOut = null
        ov.cuesIn = null
        ov.out = null
        ov.`in` = null
        ov.preset = null
        for (k in ForkV2MixOverride.LANES) ov.setLane(k, null)
    }

    /** The saved jumps on the plan: a plain blend or crossfade plays those inside the mix; what is left out goes to [notes]. */
    internal fun plan(ov: ForkV2MixOverride, p: ForkV2Planner.Plan, notes: MutableList<String>) {
        fun inMix(cues: Array<DoubleArray>?, song: String, first: Double): List<DoubleArray>? {
            if (cues == null) return null
            if (!played(p)) {
                notes += "$song's cue jumps aren't played in this kind of mix: $song plays straight on"
                return null
            }
            val r = cues.filter { it[0] < p.durationSec - 0.05 && it[0] > first }
            if (r.size < cues.size) notes += "${cues.size - r.size} of $song's cue jumps lie outside the mix (${forkV2Format("%.1f", p.durationSec)} s): left out"
            return r.takeIf { it.isNotEmpty() }?.map { it.copyOf() }
        }
        inMix(ov.cuesIn, "B", max(0.0, p.inDelaySec))?.let { cues ->
            // a jump's speed holds until the next one with its own: written out, so that each says its speed
            var speed = 0.0
            p.cuesIn = lastPlaysOn(
                cues.map { q ->
                    if (speedOf(q) > 0) speed = q[3]
                    if (speed > 0) doubleArrayOf(q[0], q[1], if (q.size > 2) q[2] else 0.0, speed) else q
                },
            )
        }
        inMix(ov.cuesOut, "A", -1.0)?.let { p.cuesOut = it.toTypedArray() }
        if (isRoll(p.cuesOut)) p.trim?.outDb = 0.0
    }

    private fun lastPlaysOn(cues: List<DoubleArray>): Array<DoubleArray> =
        Array(cues.size) {
            val q = cues[it]
            if (it < cues.lastIndex) q else if (speedOf(q) > 0) doubleArrayOf(q[0], q[1], 0.0, q[3]) else q.copyOf(2)
        }

    /** The mix seconds the next song plays straight on from its mix-in: up to its first saved jump, else [all] of the mix. */
    internal fun firstRun(ov: ForkV2MixOverride?, all: Double): Double =
        ov?.takeIf { !it.loop() }?.cuesIn?.firstOrNull()?.let { min(all, it[0]) } ?: all

    // ---------------------------------------------------------------------------------------------
    // editing a build-up (editor.md §7)

    /** Which fields an edit sets. */
    class Edit(val preset: Boolean = false, val bars: Boolean = false, val beatMatch: Boolean = false, val window: Boolean = false)

    /** Whether an edit of [saved] is the first one of Auto's own build-up, planned as [p]. */
    fun fresh(saved: ForkV2MixOverride?, p: ForkV2Planner.Plan?): Boolean =
        p?.tools?.build == true && saved?.cuesOut == null && saved?.cuesIn == null

    /**
     * [next], the edit [e] of [saved] already on it, with its build-up kept whole: the first edit takes Auto's lanes,
     * window, length and roll from [p], the plan shown; moving the playing song's window moves the roll along. Another
     * length or beat match, or no place any more, gives the pair back to Auto, another preset drops the roll. Any other mix stays as it is.
     */
    fun edited(saved: ForkV2MixOverride?, next: ForkV2MixOverride, e: Edit, p: ForkV2Planner.Plan?, gridOut: ForkV2EditorGeometry.EditorGrid?, gridIn: ForkV2EditorGeometry.EditorGrid?) {
        val first = fresh(saved, p) && (e.window || (e.preset && next.preset == "custom"))
        if (first) {
            if (next.preset != "custom") {
                next.preset = "custom"
                autoLanes(next, p!!, gridOut)
            }
            if (next.bars == 0) next.bars = p!!.bars
            if (next.out == null && next.`in` == null) {
                next.out = ForkV2EditorGeometry.positionOf(p!!.mixOutTrackTime, gridOut, false, false)
                next.`in` = ForkV2EditorGeometry.positionOf(p.mixInTrackTime, gridIn, false, false)
            }
            next.cuesOut = p!!.cuesOut
        }
        if (p != null && p.bars in LENGTHS && p.style != "crossfade" && p.style != "loop" && next.cuesOut == null && next.cuesIn == null) {
            // a drawn mix is never searched: the first change of the curves keeps the place and the length shown (editor.md §7)
            if (e.preset && next.preset == "custom" && saved?.preset != "custom" && next.out == null && next.`in` == null) {
                next.out = ForkV2EditorGeometry.positionOf(p.mixOutTrackTime, gridOut, false, false)
                next.`in` = ForkV2EditorGeometry.positionOf(p.mixInTrackTime, gridIn, false, false)
                if (next.bars == 0) next.bars = p.bars
            }
            // nor is a placed one, and Auto picks a plain blend's length together with its place (§6)
            if (e.window && next.bars == 0 && (next.out != null || next.`in` != null) && p.style == "blend" && p.shape == null) next.bars = p.bars
        }
        val roll = next.cuesOut ?: return
        if (!isRoll(roll)) return
        if (e.preset && next.preset != "custom") {
            next.cuesOut = null
            next.cuesIn = null
            if (next.presetOrAuto() == "auto") {
                next.out = null
                next.`in` = null
            }
            return
        }
        val length = e.bars && next.bars != (saved?.bars ?: 0)
        val match = e.beatMatch && next.beatMatchOrAuto() != (saved?.beatMatchOrAuto() ?: "auto")
        val unplaced = e.window && next.out == null && next.`in` == null
        if (!first && !e.preset && (length || match || unplaced)) return toAuto(next)
        val to = next.out?.takeIf { e.window } ?: return
        val by = to.sec - (saved?.out?.sec ?: p?.mixOutTrackTime ?: return)
        if (abs(by) > 1e-6) next.cuesOut = Array(roll.size) { i -> roll[i].copyOf().also { it[1] = r3(max(0.0, it[1] + by)) } }
    }

    /**
     * What Auto plays in [p] as [ov]'s lanes, each curve drawn with as few points as show it. False, and [ov] as it was, for
     * a loop mix or a plan without curves. Auto's own faders have the loudness trim on them, which a custom mix gets again,
     * so it is taken off; those of a quiet opening fit its own length only, which a pick can't hold, so the plain fade's
     * lanes are for that one; those of a preset it picked ([ForkV2Planner.Plan.preset]) have none yet.
     */
    fun autoLanes(ov: ForkV2MixOverride, p: ForkV2Planner.Plan, gridOut: ForkV2EditorGeometry.EditorGrid?): Boolean {
        val curves = p.curves ?: return false
        if (p.style == "loop" || p.leadSec > 0 || !(p.durationSec > 0) || curves.out["gain"].isNullOrEmpty() || curves.`in`["gain"].isNullOrEmpty()) return false
        val c = ForkV2DrawEditor.ctx(p, gridOut)
        val trim = p.trim.takeIf { p.preset == null }
        val trimIn = 10.0.pow((trim?.inDb ?: 0.0) / 20)
        val trimOut = 10.0.pow((trim?.outDb ?: 0.0) / 20)

        fun untrimmed(key: String, out: Boolean, q: DoubleArray): Double {
            if (key != "gain") return q[1]
            val x = (q[0] / p.durationSec).coerceIn(0.0, 1.0)
            val s = x * x * (3 - 2 * x)
            return q[1] / if (out) 1 + (trimOut - 1) * s else trimIn + (1 - trimIn) * s
        }
        for ((lane, keys) in ForkV2Drawing.KEYS) {
            fun side(all: Map<String, Array<DoubleArray>>, out: Boolean) =
                keys.mapNotNull { key ->
                    // (the times are rounded to 0.1 ms: the last point can lie just past the end)
                    val pts = all[key].orEmpty().filter { it[0] >= -1e-6 && it[0] <= p.durationSec + 1e-3 }
                    if (pts.isEmpty()) null else key to thin(key, pts.map { q -> doubleArrayOf(r3(c.x(max(0.0, min(q[0], p.durationSec)))), value(key, untrimmed(key, out, q))) })
                }.toMap()
            var echo = 0.0
            var delay = 0.0
            if (lane == "fx") {
                curves.fxTime?.let { t ->
                    val beat = if (p.beatSec > 0) p.beatSec else c.beatSec
                    if (t[0] > 0) echo = listOf(1.0, 0.75, 0.5).minByOrNull { abs(it - t[0] / beat) }!!
                    if (t[1] > 0) delay = listOf(0.75, 0.5).minByOrNull { abs(it - t[1] / beat) }!!
                }
            }
            val d = ForkV2Drawing.normalize(lane, ForkV2Drawing(lane, c.unit, side(curves.out, true), side(curves.`in`, false), echo, delay))
            if (d is ForkV2Drawing) ov.setLane(lane, null, d) else ov.setLane(lane, "none")
        }
        val looped = if (p.loopSec > 0 && p.beatSec > 0) jround(p.loopSec / p.beatSec).toInt() else 0
        ov.setLane("looping", ForkV2MixOverride.LOOP_BEATS.entries.firstOrNull { it.value == looped }?.key)
        return true
    }

    /** [d] with as few points a curve as show it: a shape read back has some too close to pick one out. */
    fun thinned(d: ForkV2Drawing): ForkV2Drawing {
        var r = d
        for (out in listOf(true, false)) for ((key, pts) in d.side(out)) r = r.with(key, out, thin(key, pts.toList()))
        return r
    }

    private fun value(key: String, v: Double) = if (key.endsWith("Hz")) jround(v).toDouble() else r3(if (key == "gain") min(1.0, v) else v)

    /** The points that draw a line within half a percent of its lane's height, [THIN_POINTS] at most (Ramer-Douglas-Peucker). */
    private fun thin(key: String, pts: List<DoubleArray>): Array<DoubleArray> {
        if (pts.size <= 2) return pts.toTypedArray()
        val y = DoubleArray(pts.size) { ForkV2DrawEditor.norm(key, pts[it][1]) }
        val span = max(1e-6, pts.last()[0] - pts[0][0])
        val x = DoubleArray(pts.size) { (pts[it][0] - pts[0][0]) / span }
        var most = 0.005
        while (true) {
            val keep = BooleanArray(pts.size) { it == 0 || it == pts.lastIndex }
            val open = ArrayDeque(listOf(0 to pts.lastIndex))
            while (open.isNotEmpty()) {
                val (a, b) = open.removeLast()
                var best = -1
                var off = most
                for (i in a + 1 until b) {
                    val f = if (x[b] - x[a] > 1e-9) (x[i] - x[a]) / (x[b] - x[a]) else 0.0
                    // a step, two points at one x, is kept whole
                    val step = x[i] == x[i - 1] || x[i] == x[i + 1]
                    val far = if (step) Double.POSITIVE_INFINITY else abs(y[i] - (y[a] + (y[b] - y[a]) * f))
                    if (far > off) {
                        off = far
                        best = i
                    }
                }
                if (best > 0) {
                    keep[best] = true
                    open.addLast(a to best)
                    open.addLast(best to b)
                }
            }
            val out = pts.filterIndexed { i, _ -> keep[i] }
            if (out.size <= THIN_POINTS || most > 1) return out.toTypedArray()
            most *= 1.5
        }
    }

    private const val THIN_POINTS = 64

    private fun r3(v: Double) = jround(v * 1e3) / 1e3
}
