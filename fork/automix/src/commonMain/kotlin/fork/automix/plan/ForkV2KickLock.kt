/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Automix v2's kick lock (the extension's automix.js kickLock). Beat
 * trackers put a beat tens of ms off its kick, differently per song, and two kicks 30 ms apart
 * flam. Over the blend and 8 beats either side, each song's kick onsets (35-140 Hz level, 10 ms
 * smoothing, its rise over 10 ms, every 1 ms) are folded into 256 bins of the playing song's beat;
 * the next song's cue moves by the shift (under an eighth of a beat) that lines its profile up,
 * when the two match well (0.5) and much better than as planned (by 0.2). Pure Kotlin; a port of
 * the phone's KickLock.java. Where the beats measured inside the blend say the next song is further off
 * ([beatShift]), that start is tried too and taken when the kicks fit much better there. Where the kicks can't be
 * compared at all, beats that are steadily apart ([beatGap]) decide.
 */
object ForkV2KickLock {
    internal const val HOP = 0.001
    internal const val BINS = 256
    internal const val CONTEXT_BEATS = 8
    internal const val LIMIT = BINS / 8

    /** [match] at the shift, and its [gain] over the match as planned: the weaker the match, the more it has to gain. */
    internal fun moves(match: Double, gain: Double) = gain >= 0.2 && match >= 0.35 && match + gain >= 0.7

    /** Mono samples, their rate, the song second of data[0]. */
    class Side(val data: FloatArray, val rate: Double, val origin: Double)

    /** The cue shift (seconds of the next song; positive: its kick comes late), or why none. */
    class Result {
        var none: String? = null
        var shift = Double.NaN
        var score = Double.NaN
        var gain = Double.NaN

        /** The match without the shift. */
        internal var asPlanned = Double.NaN

        /** Moved by the measured beats alone: the kicks had no say. */
        var byBeats = false

        override fun toString(): String =
            if (byBeats) forkV2Format("kick lock: next song's cue %+.1f ms by the measured beats", shift * 1000)
            else if (none != null) "kick lock: " + none + (if (score.isNaN()) "" else " (match $score, gain $gain)")
            else forkV2Format("kick lock: next song's cue %+.1f ms (match %.3f, gain %.3f)", shift * 1000, score, gain)
    }

    internal fun biquad(x: FloatArray, lowpass: Boolean, f: Double, sr: Double): FloatArray {
        val w = 2 * PI * f / sr
        val cw = cos(w)
        val al = sin(w) / (2 * sqrt(0.5))
        val b1 = if (lowpass) 1 - cw else -(1 + cw)
        val b0 = abs(b1) / 2
        val a0 = 1 + al
        val B0 = b0 / a0
        val B1 = b1 / a0
        val B2 = b0 / a0
        val A1 = -2 * cw / a0
        val A2 = (1 - al) / a0
        val y = FloatArray(x.size)
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0
        for (i in x.indices) {
            val v = B0 * x[i] + B1 * x1 + B2 * x2 - A1 * y1 - A2 * y2
            x2 = x1
            x1 = x[i].toDouble()
            y2 = y1
            y1 = v
            y[i] = v.toFloat()
        }
        return y
    }

    /** A side's kick onset strength by song second (NaN outside it), or null when under a second of audio. */
    internal fun kickOnsets(side: Side, from: Double, to: Double): ((Double) -> Double)? {
        val r = side.rate
        val a = max(0.0, floor((from - side.origin) * r)).toInt()
        val b = min(side.data.size.toDouble(), ceil((to - side.origin) * r)).toInt()
        if (b - a < r) return null
        var x = side.data.copyOfRange(a, b)
        x = biquad(x, false, 35.0, r)
        x = biquad(x, false, 35.0, r)
        x = biquad(x, true, 140.0, r)
        x = biquad(x, true, 140.0, r)
        val alpha = 1 - exp(-1 / (0.010 * r))
        val step = max(1L, jround(HOP * r)).toInt()
        val levels = DoubleArray((x.size + step - 1) / step)
        var n = 0
        var level = 0.0
        for (i in x.indices) {
            level += alpha * (x[i].toDouble() * x[i] - level)
            if (i % step == 0) levels[n++] = ln1p(level * 1e4)
        }
        val values = DoubleArray(n)
        for (i in 10 until n) values[i] = max(0.0, levels[i] - levels[i - 10])
        val origin = side.origin + a / r
        // a step is whole samples: at 44.1 kHz's 3150 Hz it is 3, so 0.952 ms and not HOP's 1 ms
        val hop = step / r
        return { t ->
            val i = jround((t - origin) / hop)
            if (i >= 0 && i < values.size) values[i.toInt()] else Double.NaN
        }
    }

    /** The two songs' second at output second t of a blend plan (before it: its first speed; after: its last). */
    internal class Clocks {
        var D = 0.0
        var inPerOut = 0.0
        lateinit var out: (Double) -> Double
        lateinit var `in`: (Double) -> Double
    }

    internal fun blendClocks(m: ForkV2Planner.Plan): Clocks {
        val c = Clocks()
        val gl = m.glide
        if (gl != null) {
            val G = ForkV2Planner.glideSteps(gl.q, gl.beats, gl.beatOutSec)
            val B = G.outRate.size
            c.D = G.total
            c.inPerOut = G.beatInSec / gl.beatOutSec
            c.out = { t -> along(G, t, m.mixOutTrackTime, gl.beatOutSec, G.outRate, G.outRate[B - 1]) }
            c.`in` = { t -> along(G, t, m.mixInTrackTime, G.beatInSec, G.inRate, 1.0) }
            return c
        }
        val outRate = if (m.outRate > 0) m.outRate else 1.0
        val rate = if (m.rate > 0) m.rate else 1.0
        c.D = m.durationSec
        c.inPerOut = rate / outRate
        c.out = { t -> m.mixOutTrackTime + t * outRate }
        c.`in` = { t -> m.mixInTrackTime + t * rate }
        return c
    }

    private fun along(G: ForkV2Planner.GlideSteps, t: Double, base: Double, beatSec: Double, rates: DoubleArray, after: Double): Double {
        val B = rates.size
        if (t < 0) return base + t * rates[0]
        if (t >= G.total) return base + B * beatSec + (t - G.total) * after
        var k = 0
        while (k + 1 < B && G.at[k + 1] <= t) k++
        return base + k * beatSec + (t - G.at[k]) * rates[k]
    }

    /**
     * A whole song's kick onsets, small enough to keep: a byte for every ms. [data] is the song in mono from its start, at
     * a [rate] of whole kHz.
     */
    fun keptOnsets(data: FloatArray, rate: Double, wanted: () -> Unit = {}): ByteArray {
        require(rate % 1000 == 0.0) { "$rate Hz" }
        val side = Side(data, rate, 0.0)
        val kept = ByteArray((data.size / (rate / 1000)).toInt())
        for (from in kept.indices step KEPT_PIECE) {
            wanted()
            val to = min(kept.size, from + KEPT_PIECE)
            // a second before the piece, for the filters to settle
            val at = kickOnsets(side, from * HOP - 1, to * HOP + 0.05) ?: continue
            for (i in from until to) {
                val v = at(i * HOP)
                if (!v.isNaN()) kept[i] = min(255L, jround(v * KEPT_STEPS)).toInt().toByte()
            }
        }
        return kept
    }

    private fun kept(onsets: ByteArray): ((Double) -> Double)? {
        if (onsets.size * HOP < 1) return null
        return { t ->
            val i = jround(t / HOP)
            if (i >= 0 && i < onsets.size) (onsets[i.toInt()].toInt() and 0xff) / KEPT_STEPS else Double.NaN
        }
    }

    private const val KEPT_PIECE = 30_000
    private const val KEPT_STEPS = 30.0

    /** The same from both songs' [keptOnsets]. */
    fun kickLock(m: ForkV2Planner.Plan, outKept: ByteArray, inKept: ByteArray): Result? =
        lock(m, { _, _ -> kept(outKept) }, { _, _ -> kept(inKept) })

    /** null for a plan that isn't a beatmatched blend. */
    fun kickLock(m: ForkV2Planner.Plan, outSide: Side, inSide: Side): Result? =
        lock(m, { a, b -> kickOnsets(outSide, a, b) }, { a, b -> kickOnsets(inSide, a, b) })

    /**
     * How far the next song's measured beats lie from the playing one's inside a plain blend ([ForkV2Planner.Plan.beatShift]):
     * a grid fits a whole song and can be off in the part that is mixed.
     */
    internal fun beatShift(m: ForkV2Planner.Plan, cur: ForkV2Analysis?, next: ForkV2Analysis?): Double {
        if (m.style != "blend" || m.shape != null || !(m.beatSec > 0)) return 0.0
        val ck = blendClocks(m)
        val beatIn = m.beatSec * ck.inPerOut
        val a = phase(cur?.tailBeats?.beats ?: return 0.0, m.mixOutTrackTime, ck.out(ck.D), m.beatSec) ?: return 0.0
        val b = phase(next?.headBeats?.beats ?: return 0.0, m.mixInTrackTime, ck.`in`(ck.D), beatIn) ?: return 0.0
        val d = b - a - jround(b - a)
        return if (abs(d) > LIMIT / BINS.toDouble()) jround(d * beatIn * 1e4) / 1e4 else 0.0
    }

    /** Where in a beat of [interval], counted from [from], these beats lie up to [to]; null when they are few or don't agree. */
    private fun phase(beats: DoubleArray, from: Double, to: Double, interval: Double): Double? {
        val angles = beats.filter { it >= from - 0.1 && it <= to + 0.1 }.map { 2 * PI * (it - from) / interval }
        val x = angles.sumOf { cos(it) }
        val y = angles.sumOf { sin(it) }
        return if (angles.size >= 8 && sqrt(x * x + y * y) >= 0.5 * angles.size) atan2(y, x) / (2 * PI) else null
    }

    /**
     * The gap between the two songs' measured beats inside a plain blend, in the next song's seconds (positive: it is
     * late), where every beat says about the same: 40 ms early or 50 ms late, to 120 ms. 0 for any other. The beats are
     * paired, each with the nearest of the other song; of a song in half time only its own are.
     */
    internal fun beatGap(m: ForkV2Planner.Plan, cur: ForkV2Analysis?, next: ForkV2Analysis?): Double {
        if (m.style != "blend" || m.shape != null || !(m.beatSec > 0)) return 0.0
        val ck = blendClocks(m)
        fun heard(beats: DoubleArray, clock: (Double) -> Double) =
            beats.filter { it >= clock(0.0) - 0.1 && it <= clock(ck.D) + 0.1 }.map { outputSecond(clock, it, ck.D) }
        val a = heard(cur?.tailBeats?.beats ?: return 0.0, ck.out)
        val b = heard(next?.headBeats?.beats ?: return 0.0, ck.`in`)
        if (a.size < MIN_BEATS || b.size < MIN_BEATS) return 0.0
        fun toNearest(from: List<Double>, to: List<Double>) = from.map { t -> t - to.minBy { abs(t - it) } }
        val gaps = if (a.size < b.size * 0.75) toNearest(a, b).map { -it } else toNearest(b, a)
        val gap = middle(gaps)
        if (middle(gaps.map { abs(it - gap) }) > STEADY_SEC || gap > MOST_GAP_SEC || gap < -MOST_GAP_SEC || (gap < LATE_SEC && gap > -EARLY_SEC)) return 0.0
        return jround(gap * (ck.`in`(ck.D) - ck.`in`(0.0)) / ck.D * 1e4) / 1e4
    }

    /** When [clock] is at [second]; it only goes forward. */
    private fun outputSecond(clock: (Double) -> Double, second: Double, D: Double): Double {
        var lo = -1.0
        var hi = D + 1
        repeat(40) {
            val t = (lo + hi) / 2
            if (clock(t) < second) lo = t else hi = t
        }
        return (lo + hi) / 2
    }

    private fun middle(values: List<Double>) = values.sorted()[values.size / 2]

    private const val MIN_BEATS = 8
    private const val STEADY_SEC = 0.015
    private const val EARLY_SEC = 0.04
    private const val LATE_SEC = 0.05
    private const val MOST_GAP_SEC = 0.12

    /** Below this the kicks as planned say nothing. */
    private const val NO_MATCH = 0.3

    private fun lock(
        m: ForkV2Planner.Plan,
        outOnsets: (Double, Double) -> ((Double) -> Double)?,
        inOnsets: (Double, Double) -> ((Double) -> Double)?,
    ): Result? {
        val r = byKicks(m, outOnsets, inOnsets) ?: return null
        if (r.none == null || m.windowIn || m.beatGap == 0.0 || r.asPlanned >= NO_MATCH || m.mixInTrackTime + m.beatGap < 0) return r
        return Result().also {
            it.shift = m.beatGap
            it.score = r.score
            it.gain = r.gain
            it.asPlanned = r.asPlanned
            it.byBeats = true
        }
    }

    private fun byKicks(
        m: ForkV2Planner.Plan,
        outOnsets: (Double, Double) -> ((Double) -> Double)?,
        inOnsets: (Double, Double) -> ((Double) -> Double)?,
    ): Result? {
        val own = match(m, outOnsets, inOnsets) ?: return null
        if (m.beatShift == 0.0 || own.asPlanned.isNaN() || m.mixInTrackTime + m.beatShift < 0) return own
        val there = match(m.copy().also { it.mixInTrackTime += m.beatShift }, outOnsets, inOnsets) ?: return own
        val score = if (there.none == null) there.score else there.asPlanned
        val gain = jround((score - own.asPlanned) * 1000) / 1000.0
        // (not measured there: NaN, so its own answer)
        if (!(score > (if (own.none == null) own.score else own.asPlanned)) || !moves(score, gain)) return own
        return Result().also {
            it.shift = m.beatShift + (if (there.none == null) there.shift else 0.0)
            it.score = score
            it.gain = gain
            it.asPlanned = own.asPlanned
        }
    }

    /** The shift that lines the two songs' kicks up over the blend. */
    private fun match(
        m: ForkV2Planner.Plan,
        outOnsets: (Double, Double) -> ((Double) -> Double)?,
        inOnsets: (Double, Double) -> ((Double) -> Double)?,
    ): Result? {
        val interval = m.beatSec
        if (m.windowIn) {
            // a mix-in placed in the editor: a shift of up to an eighth of a beat would undo a nudge
            val r = Result()
            r.none = "the mix-in was placed in the editor"
            return r
        }
        if (!ForkV2Planner.kickLockAllowed(m) || !(interval > 0)) return null
        val ck = blendClocks(m)
        val context = CONTEXT_BEATS * interval
        val outAt = outOnsets(ck.out(-context) - 0.05, ck.out(ck.D + context) + 0.05)
        val inAt = inOnsets(ck.`in`(-context) - 0.05, ck.`in`(ck.D + context) + 0.05)
        val r = Result()
        if (outAt == null || inAt == null) {
            r.none = "not enough audio"
            return r
        }
        val sums = arrayOf(DoubleArray(BINS), DoubleArray(BINS))
        val counts = arrayOf(IntArray(BINS), IntArray(BINS))
        val steps = floor((ck.D + 2 * context) / HOP).toLong()
        var s = 0L
        while (s < steps) {
            val t = -context + s * HOP
            val o = ck.out(t)
            val ph = (o - m.mixOutTrackTime) / interval
            val bin = min((BINS - 1).toDouble(), floor((ph - floor(ph)) * BINS)).toInt()
            val vo = outAt(o)
            val vi = inAt(ck.`in`(t))
            if (!vo.isNaN()) {
                sums[0][bin] += vo
                counts[0][bin]++
            }
            if (!vi.isNaN()) {
                sums[1][bin] += vi
                counts[1][bin]++
            }
            s++
        }
        val L = profile(sums[0], counts[0])
        val R = profile(sums[1], counts[1])
        if (L == null || R == null) {
            r.none = "no clear kick"
            return r
        }
        var ll = 0.0
        var rr = 0.0
        for (b in 0 until BINS) {
            ll += L[b] * L[b]
            rr += R[b] * R[b]
        }
        val norm = sqrt(ll * rr)
        if (!(norm > 0)) {
            r.none = "no clear kick"
            return r
        }
        var best = 0
        for (sh in -LIMIT..LIMIT) if (score(L, R, sh, norm) > score(L, R, best, norm)) best = sh
        r.score = jround(score(L, R, best, norm) * 1000) / 1000.0
        r.asPlanned = jround(score(L, R, 0, norm) * 1000) / 1000.0
        r.gain = jround((score(L, R, best, norm) - score(L, R, 0, norm)) * 1000) / 1000.0
        if (abs(best) >= LIMIT || !moves(r.score, r.gain)) {
            r.none = "the kicks already line up, or match too loosely"
            return r
        }
        r.shift = (best / BINS.toDouble()) * interval * ck.inPerOut
        return r
    }

    private fun profile(sums: DoubleArray, counts: IntArray): DoubleArray? {
        val means = DoubleArray(BINS)
        var mean = 0.0
        var peak = Double.NEGATIVE_INFINITY
        var all = true
        for (i in 0 until BINS) {
            means[i] = sums[i] / max(1, counts[i])
            mean += means[i]
            peak = max(peak, means[i])
            if (counts[i] == 0) all = false
        }
        mean /= BINS
        if (!all || !(mean > 0) || !(peak > 2 * mean)) return null
        for (i in 0 until BINS) means[i] -= mean
        return means
    }

    private fun score(L: DoubleArray, R: DoubleArray, sh: Int, norm: Double): Double {
        var s = 0.0
        for (b in 0 until BINS) s += L[b] * R[(((b + sh) % BINS) + BINS) % BINS]
        return s / norm
    }
}
