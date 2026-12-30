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

/**
 * Auto's tools (the extension's versions.md "Auto's tools", the user 2026-12-15: "yes, auto should use all new tools";
 * automix.js `autoTools`, `applyTools`). Until then Automix v2 planned every blend with its own fader
 * and filters (`djShape`) and never used what the editor plays for presets, Custom and imported mixes: a preset's lanes
 * (editor.md §2), the Effects lane (§12), the Looping lane (§13), B's cue jumps (mix-file.md rule 2) or a length outside
 * 4-8 bars. DJs use exactly these, and Spotify's own Auto mixes do too (25 of its exported mixes loop).
 *
 * Its own plain blend ([own], [plainBlend]: rule 1) now picks, from the analysis the planner already reads (levels,
 * voices, beat, keys), so a pair keeps its tools from tick to tick:
 * - one lane move (rule 3: Slam, Rise, Melt, a start bass swap, the 3-band fade, Wave), played as the preset plays;
 * - an Effects tail (rule 4: a reverb or an echo, its time on the mix's beat at its end);
 * - the Looping lane (rule 5: A's first bar or two, when A would sing or drop out later in the window);
 * - B cued to its hook over the window's last bar (rule 6);
 * - or, alone and before all of these, the build-up (rules 10 and 12, [buildUp]): A's last beat rolls into B's drop.
 * The longer window over a long intro (rule 7) is [ForkV2BestSpot]'s; the rotation (rule 8) is [ForkV2Moves]'.
 *
 * With nothing fitting, the blend is today's, curve for curve: [autoTools] answers null.
 */
object ForkV2Tools {
    /** Unsung: a voice risk known and under this (rule 2). */
    internal const val TOOL_UNSUNG = 0.3

    /** B sung over the tail's span: a risk this or more (rule 4). */
    internal const val TOOL_B_SUNG = 0.5

    /** A beat: the bass curve's mean this or more, as beatPresence 0.5 (rule 2). */
    internal const val TOOL_BEAT = 0.3

    /** Keys compatible for a full overlap: both trusted ([ForkV2Planner.TRUSTED_KEY]) and the key score this or more. */
    internal const val TOOL_KEYS = 0.65

    /** B's beat grid confident enough to jump on (rule 6). */
    internal const val TOOL_CUE_GRID = 0.6

    /** Slam: B's level over x 0.5-0.75 at least this times its 0.25-0.5. */
    internal const val TOOL_DROP = 1.4

    /** Rise: B's second half at least this times its first. */
    internal const val TOOL_BUILD = 1.2

    /** Melt: A's second half at most this times its first (and Rise: A's over it). */
    internal const val TOOL_FALL = 0.8

    /** Wave: each side's second half within 1/this to this times its first. */
    internal const val TOOL_STEADY = 1.18

    /**
     * The build-up (rule 10): B's drop is in its first [BUILD_MAX_IN_SEC], at [BUILD_AFTER] of its usual level or louder
     * and not out of silence ([BUILD_BEFORE]); A plays at [BUILD_A_FULL] of its own up to the roll.
     */
    private const val BUILD_MAX_IN_SEC = 60.0
    private const val BUILD_AFTER = 0.9
    private const val BUILD_BEFORE = 0.1
    private const val BUILD_A_FULL = 0.7

    /** A's high-pass at the drop, B's level under the roll and over its last repeats. */
    private const val BUILD_HP_HZ = 400.0
    private const val BUILD_UNDER = 0.75
    private const val BUILD_BACK = 0.45

    /** The start bass swap: not a preset, a Custom set (rule 3). */
    private val BASS_START = arrayOf<String?>("smooth", "startBassSwap", "none", "none", "none")

    /** What Auto's tools found for a pair: each a value and why it fits, or null (rules 3-6). */
    class Tools(
        val lane: Pair<String, String>?,
        val fx: Pair<String, String>?,
        val looping: Pair<String, String>?,
        /** The cue [t, s] (mix second t, B's song second s) and why. */
        val cue: Pair<DoubleArray, String>?,
        /** The build-up, which plays alone: the others are null. */
        val build: Build? = null,
    )

    /**
     * A build-up (rule 10): B starts at [mixIn] so that the window ends on its drop; from mix second [rollAt] A repeats the
     * beat before it by the jumps [cues], a [beat] of the mix long, then a half, then a quarter.
     */
    class Build(
        val mixIn: Double,
        val clash: Double,
        val beat: Double,
        val rollAt: Double,
        val cues: Array<DoubleArray>,
        val trim: ForkV2Planner.Trim?,
        val why: String,
    )

    /**
     * What the plan took (plan.schema.json `tools`, rule 9): the moves as the rotation counts them (rule 8: the lane move,
     * `echoTail` or `reverbTail`, `looping`, `cue`, `build`), why each fits, and what was set.
     */
    class Applied(
        val moves: List<String>,
        val why: List<String>,
        val lanes: String?,
        val fx: String?,
        val looping: String?,
        val cue: Boolean,
        val build: Boolean = false,
    )

    /**
     * Rule 1, the pick side (automix.js plan's `own`): Automix v2, both songs analysed, nothing of the editor picked but a
     * length: no preset but Auto, no lanes, no `family` (a migrated overview pick), no window, beat match Auto (an imported
     * mix plays as Sync, [ForkV2MixOverride.beatMatchOf]), no cue jumps and no late entry of B.
     */
    internal fun own(s: ForkV2Planner.Settings, from: ForkV2Analysis?, to: ForkV2Analysis?, ov: ForkV2MixOverride?, late: Double): Boolean =
        s.version == 3 && from != null && to != null && !(late > 0) &&
            (ov == null || (!ov.forced() && ov.family == null && (ov.preset == null || ov.preset == "auto") && ov.beatMatchOf() == "auto" && ov.cuesOut == null && ov.cuesIn == null))

    /** Rule 1, the plan side: a plain blend, not a ladder shape (drop-in, muffle, echo out), fallback, hand-over or bridge. */
    internal fun plainBlend(p: ForkV2Planner.Plan): Boolean =
        p.v2 && p.style == "blend" && p.shape == null && !p.fallback && !p.handoff && !p.bridge && !p.unanalysed &&
            p.preset == null && p.cuesIn == null && !(p.inDelaySec > 0) && p.curves != null

    /**
     * The tools that fit [p] (automix.js autoTools), from [cur] (the playing song as the outgoing side sees it) and [next];
     * [sung]: both songs' spans as the planner reads them. Null when the grids are missing or nothing fits.
     */
    fun autoTools(p: ForkV2Planner.Plan, cur: ForkV2Analysis, next: ForkV2Analysis, sung: ForkV2Planner.Sung): Tools? {
        val g = ForkV2Planner.gridOf(cur)
        val tg = ForkV2Planner.gridOf(next)
        if (g == null || tg == null || p.bars <= 0 || !(p.durationSec > 0)) return null
        buildUp(p, cur, next, g, tg, sung)?.let { return Tools(null, null, null, null, it) }
        val bars = p.bars
        val outSpan = bars * g.barSec
        val pg = p.glide
        val inPerOut = if (pg != null && pg.q != 0.0) 1 / pg.q else (if (p.rate != 0.0) p.rate else 1.0) / (if (p.outRate != 0.0) p.outRate else 1.0)
        val inSpan = outSpan * inPerOut
        val o = p.mixOutTrackTime
        val i = p.mixInTrackTime
        // rule 2: what the plan reads, per side over its own span of the blend (fractions x of the window)
        fun aL(f0: Double, f1: Double) = ForkV2Planner.ampMean(cur, o + f0 * outSpan, o + f1 * outSpan)
        fun bL(f0: Double, f1: Double) = ForkV2Planner.ampMean(next, i + f0 * inSpan, i + f1 * inSpan)
        val uA = if (cur.loudnessCurve?.values?.isNotEmpty() == true) ForkV2Planner.usualLevel(cur) else Double.NaN
        val uB = if (next.loudnessCurve?.values?.isNotEmpty() == true) ForkV2Planner.usualLevel(next) else Double.NaN
        val levels = uA > 0 && uB > 0
        fun ratio(x: Double, y: Double) = if (x > 0 && y > 0) x / y else Double.NaN
        fun aRisk(f0: Double, f1: Double) = ForkV2Planner.voiceRisk(cur, o + f0 * outSpan, o + f1 * outSpan, sung.out)
        fun bRisk(f0: Double, f1: Double) = ForkV2Planner.voiceRisk(next, i + f0 * inSpan, i + f1 * inSpan, sung.`in`)
        fun unsung(r: Double) = !r.isNaN() && r < TOOL_UNSUNG
        val h = p.harmonic
        val keys = h != null && h.confidence >= ForkV2Planner.TRUSTED_KEY && (h.score >= TOOL_KEYS || (ForkV2Planner.keySteps(cur, next) ?: 6) <= 1)
        val clash = if (p.clash.isNaN()) 0.0 else p.clash
        val midSwap = p.swapMoved == null || p.swapMoved == ForkV2Planner.FOR_THE_BASS
        fun x2(v: Double) = forkV2Format("%.2f", v)

        // rule 3: the lane moves that fit, in their order
        val fits = ArrayList<Pair<String, String>>()
        val aRise = if (levels) ratio(aL(0.5, 1.0), aL(0.0, 0.5)) else Double.NaN
        val bRise = if (levels) ratio(bL(0.5, 1.0), bL(0.0, 0.5)) else Double.NaN
        if (levels && bars % 2 == 0) {
            // (the cut never cuts a line: A unsung over the beat before the centre; no key check, the songs never overlap)
            val drop = ratio(bL(0.5, 0.75), bL(0.25, 0.5))
            val beatF = 1.0 / (bars * 4)
            if (drop >= TOOL_DROP && bL(0.5, 0.75) >= 0.8 * uB && aL(0.25, 0.5) >= 0.7 * uA && unsung(aRisk(0.5 - beatF, 0.5))) {
                fits += "slam" to "the next song drops at the centre (x${x2(drop)}): a slam"
            }
        }
        if (bars >= 4 && keys && clash <= 0.1 && bRise >= TOOL_BUILD && aRise > TOOL_FALL) fits += "rise" to "the next song builds (x${x2(bRise)}): a rise"
        if (bars >= 4 && keys && clash <= 0.15 && !aRise.isNaN() && aRise <= TOOL_FALL && midSwap) fits += "melt" to "the playing song winds down (x${x2(aRise)}): a melt"
        val aBass = ForkV2Planner.bassMean(cur, o, o + outSpan)
        val bBass = ForkV2Planner.bassMean(next, i, i + tg.barSec)
        if (!aBass.isNaN() && !bBass.isNaN() && aBass < TOOL_BEAT && bBass >= 0.5) {
            fits += "bassStart" to "no beat in the playing song, the next one's from its first bar: the bass swaps at the start"
        }
        if (bars >= 4 && keys && midSwap && clash > 0.1 && clash <= ForkV2Planner.V2_CLASH_MAX) fits += "blend" to "both sing ${jround(clash * 100)}%: a 3-band fade"
        fun steady(r: Double) = !r.isNaN() && r >= 1 / TOOL_STEADY && r <= TOOL_STEADY
        if (bars >= 4 && keys && clash <= 0.1 && midSwap && steady(aRise) && steady(bRise)) fits += "wave" to "both songs steady: a wave"
        // rule 8: a move heard on the last two mixes isn't picked; one not heard last time comes first
        val open = fits.filter { !ForkV2Moves.avoidedTool(it.first) }
        val lane = open.firstOrNull { !ForkV2Moves.heardLast(it.first) } ?: open.firstOrNull()
        val L = lane?.first

        // rule 4: the tail
        var fx: Pair<String, String>? = null
        if (L == "slam") {
            if (unsung(aRisk(0.25, 0.5))) fx = "reverbOutCenter" to "the playing song rings on over the cut"
        } else if (L != "melt" && L != "bassStart") {
            // (Rise, the 3-band fade and Wave keep A full to its last beat; Auto's own fader needs A still loud at its end)
            val full = L == "rise" || L == "blend" || L == "wave" || (levels && aL(0.85, 1.0) >= 0.6 * uA)
            val bR = bRisk(0.5, 1.0)
            if (full && unsung(aRisk(0.5, 1.0)) && !(bR >= TOOL_B_SUNG)) {
                // (a curve with no point there reads as 0, as automix.js's null does in a comparison)
                val calm = levels && or0(aL(0.5, 1.0)) < 0.7 * uA
                fx = if (calm) "reverbOutEnd" to "a calm, unsung exit: a reverb tail"
                // (a beat of 0.55 s or longer, 109 BPM or slower: the half-beat echo, so the repeats don't drag)
                else (if (g.beatSec >= 0.55) "echoHalfOutEnd" else "echo1OutEnd") to "an unsung exit at full level: an echo tail"
            }
        }
        if (fx != null && ForkV2Moves.avoidedTool(tailMove(fx.first))) fx = null

        // rule 5: the Looping lane (no glide: a glide plays no loop, editor.md §13 rule 4; not Slam: A is gone by the centre)
        var looping: Pair<String, String>? = null
        if (pg == null && L != "slam" && uA > 0 && !ForkV2Moves.avoidedTool("looping")) {
            val n = if (bars >= 8) 8 else 4
            val span = n * g.beatSec
            val l = ForkV2Planner.ampMean(cur, o, o + span)
            val beat = ForkV2Planner.bassMean(cur, o, o + span)
            if (span < outSpan - 1e-6 && unsung(ForkV2Planner.voiceRisk(cur, o, o + span, sung.out)) && !beat.isNaN() && beat >= TOOL_BEAT && l >= 0.5 * uA) {
                // ...and looping them keeps something out
                val after = ForkV2Planner.voiceRisk(cur, o + span, o + outSpan, sung.out)
                val rest = ForkV2Planner.ampMean(cur, o + span, o + outSpan)
                val gain = when {
                    !after.isNaN() && after >= TOOL_UNSUNG -> "the playing song sings later in the window"
                    ForkV2Planner.musicEnd(cur).durationSec < o + outSpan - 1e-6 -> "its music ends inside the window"
                    !rest.isNaN() && rest < 0.6 * l -> "it drops out after them"
                    else -> null
                }
                if (gain != null) looping = "loop$n" to "$n unsung beats looped: $gain"
            }
        }

        // rule 6: B cued to its hook over the window's last bar
        var cue: Pair<DoubleArray, String>? = null
        if (pg == null && L != "slam" && bars >= 2 && next.gridConfidence >= TOOL_CUE_GRID && uB > 0 && !ForkV2Moves.avoidedTool("cue")) {
            val intro = if (next.introEndSec.isNaN()) 0.0 else next.introEndSec
            val hook = ForkV2Planner.phraseAtOrAfter(tg, max(intro, tg.downbeatSec))
            val rate = if (p.rate != 0.0) p.rate else 1.0
            val tc = p.durationSec * (bars - 1) / bars
            val at = i + tc * rate
            val s = hook - tg.barSec
            val phase = (s - at) / tg.barSec
            val left = (hook - (i + inSpan)) / tg.barSec
            val bAtJump = ForkV2Planner.voiceRisk(next, at - 0.5, at, sung.`in`)
            if (left >= 8 - 1e-6 && abs(phase - jround(phase)) <= 0.02 && ForkV2Planner.ampMean(next, hook, hook + 4 * tg.barSec) >= 0.8 * uB &&
                !(or0(bAtJump) >= TOOL_B_SUNG) && hook + 4 * tg.barSec < next.durationSec - 0.3 &&
                tc >= 0.05 && tc <= 120 && p.durationSec - tc > 0.05
            ) {
                cue = doubleArrayOf(r3(tc), r3(s)) to "the next song's intro runs ${jround(left)} more bars: cued to its hook at ${forkV2Format("%.1f", hook)} s"
            }
        }
        return if (lane != null || fx != null || looping != null || cue != null) Tools(lane, fx, looping, cue) else null
    }

    /** B's first drop with [span] seconds of it before, and how much its level steps up there: a downbeat with a beat after. */
    private fun dropOf(next: ForkV2Analysis, tg: ForkV2Planner.Grid, span: Double, uB: Double): Pair<Double, Double>? {
        val bar = tg.barSec
        val last = min(next.durationSec / 4, BUILD_MAX_IN_SEC) + span
        var best: Pair<Double, Double>? = null
        var d = tg.downbeatSec - bar
        while (true) {
            d += bar
            if (d > last + 1e-6 || d + 4 * bar >= next.durationSec) break
            if (d - span < -1e-6) continue
            if (best != null && d > best.first + 1.5 * bar) break // (the step is spread over two bars at most: its strongest one)
            val after = ForkV2Planner.ampMean(next, d, d + 4 * bar)
            val step = after / max(1e-9, ForkV2Planner.ampMean(next, d - 2 * bar, d))
            if (!(step >= TOOL_DROP) || !(after >= BUILD_AFTER * uB) || !(ForkV2Planner.ampMean(next, d - span, d) >= BUILD_BEFORE * uB)) continue
            if (!(ForkV2Planner.bassMean(next, d, d + 2 * bar) >= 0.5)) continue
            if (best == null || step > best.second) best = d to step
        }
        return best
    }

    /** The build-up into B's drop (rules 10 and 12; automix.js buildUp). Strict on purpose: a wrong one is worse than none. */
    private fun buildUp(
        p: ForkV2Planner.Plan, cur: ForkV2Analysis, next: ForkV2Analysis, g: ForkV2Planner.Grid, tg: ForkV2Planner.Grid, sung: ForkV2Planner.Sung,
    ): Build? {
        val bars = p.bars
        val D = p.durationSec
        if (p.glide != null || bars < 4 || bars % 2 != 0 || !(cur.gridConfidence >= TOOL_CUE_GRID) || !(next.gridConfidence >= TOOL_CUE_GRID)) return null
        // (never twice within three mixes: a trick heard often is no trick)
        if (p.harmonic?.severeClash == true || ForkV2Moves.recentTools().takeLast(2).any { "build" in it }) return null
        val uA = if (cur.loudnessCurve?.values?.isNotEmpty() == true) ForkV2Planner.usualLevel(cur) else Double.NaN
        val uB = if (next.loudnessCurve?.values?.isNotEmpty() == true) ForkV2Planner.usualLevel(next) else Double.NaN
        if (!(uA > 0 && uB > 0)) return null
        val inSpan = D * (if (p.rate != 0.0) p.rate else 1.0)
        val o = p.mixOutTrackTime
        val (drop, step) = dropOf(next, tg, inSpan, uB) ?: return null
        val mixIn = drop - inSpan
        // rule 12: B has a beat of its own under the roll; with none, the thinning song leaves a hole before the drop
        if (!(ForkV2Planner.bassMean(next, mixIn, drop) >= TOOL_BEAT)) return null
        if (ForkV2Planner.voiceRisk(next, mixIn, drop, sung.`in`) >= TOOL_B_SUNG) return null
        // the roll: half the window, or when A is mid-line there a bar less or more (2 bars at least). The beat just heard
        // rolls, and the song is never cut inside a line (its voice unknown: no build-up)
        fun ready(n: Int): Boolean {
            val at = o + (bars - n) * g.barSec
            return ForkV2Planner.ampMean(cur, o, at) >= BUILD_A_FULL * uA && ForkV2Planner.ampMean(cur, at - g.beatSec, at) >= 0.6 * uA &&
                ForkV2Planner.voiceRisk(cur, at + 0.05, at + 0.05 + g.beatSec, sung.out) < TOOL_UNSUNG
        }
        val half = bars / 2
        val roll = listOf(half, half - 1, half + 1).firstOrNull { it in 2 until bars && ready(it) } ?: return null
        val from = r3(o + (bars - roll) * g.barSec - g.beatSec)
        val outSpan = bars * g.barSec
        val clash = or0(ForkV2Planner.vocalOverlap(cur, next, o, outSpan, mixIn, inSpan / outSpan, sung))
        if (clash > ForkV2Planner.V2_CLASH_MAX) return null
        val b = D / (bars * 4)
        val t0 = (bars - roll) * 4 * b
        val n = roll * 4
        val cues = arrayOf(
            doubleArrayOf(r3(t0), from, r3(g.beatSec)),
            doubleArrayOf(r3(t0 + n / 2.0 * b), from, r3(g.beatSec / 2)),
            doubleArrayOf(r3(t0 + n * 0.75 * b), from, r3(g.beatSec / 4)),
        )
        // (the trim never turns A down: it plays on full, and B before its drop is quieter than B as a whole)
        val trim = ForkV2Planner.loudnessTrim(cur, o, outSpan, next, mixIn, inSpan)?.also { it.outDb = 0.0 }
        return Build(mixIn, clash, b, t0, cues, trim, "the next song drops at ${forkV2Format("%.1f", drop)} s (x${forkV2Format("%.2f", step)}): a $roll-bar roll into it")
    }

    /**
     * The build-up's curves over [D] seconds (automix.js buildCurves): A full, thinning out as it rolls, each repeat chopped
     * over its last bar, cut on the drop; B under it without its bass, back a step over the last repeats, whole on the drop;
     * an echo of the last chop rings over it.
     */
    private fun buildCurves(D: Double, u: Build): ForkV2Curves {
        val b = u.beat
        val gain = arrayListOf(doubleArrayOf(0.0, 1.0))
        var t = D - 4 * b
        while (t < D - 1e-3) {
            val len = b / (1 shl max(0, u.cues.count { it[0] <= t + 2e-3 } - 1))
            val on = t + 0.7 * len
            gain += listOf(doubleArrayOf(t, 1.0), doubleArrayOf(on, 1.0), doubleArrayOf(on + 0.012, 0.0))
            t += len
            if (t < D - 1e-3) gain += doubleArrayOf(t - 0.012, 0.0)
        }
        gain += doubleArrayOf(D, 0.0)
        fun rounded(vararg c: DoubleArray) = Array(c.size) { doubleArrayOf(jround(c[it][0] * 1e4) / 1e4, c[it][1]) }
        val kill = ForkV2MixOverride.BASS_KILL_DB
        return ForkV2Curves().also { c ->
            c.durationSec = jround(D * 1e4) / 1e4
            c.bassBand = true
            c.out["gain"] = rounded(*gain.toTypedArray())
            c.out["highpassHz"] = rounded(doubleArrayOf(0.0, 20.0), doubleArrayOf(u.rollAt, 20.0), doubleArrayOf(D, BUILD_HP_HZ))
            c.out["echoSend"] = rounded(doubleArrayOf(0.0, 0.0), doubleArrayOf(D - 2 * b, 0.0), doubleArrayOf(D, 0.5))
            c.`in`["gain"] = rounded(
                doubleArrayOf(0.0, 0.0), doubleArrayOf(2 * b, BUILD_UNDER), doubleArrayOf(D - 4 * b, BUILD_UNDER),
                doubleArrayOf(D - 2 * b, BUILD_BACK), doubleArrayOf(D - 0.02, BUILD_BACK), doubleArrayOf(D, 1.0),
            )
            c.`in`["bassDb"] = rounded(doubleArrayOf(0.0, kill), doubleArrayOf(D - 0.02, kill), doubleArrayOf(D, 0.0))
            c.fxTime = ForkV2MixOverride.fxTime(0.5, 0.0, b)
        }
    }

    /**
     * The tools on the plan (automix.js applyTools, rule 9): a lane move plays as a preset does (its curves, the blend's
     * tempo, [ForkV2Planner.Plan.preset] its id, `custom` for the start bass swap); a tail, a loop or a cue on Auto's own
     * curves are added to them. The tail's echo repeats on the mix's beat at its end, where it rings over B (a glide's last
     * step: B's own tempo), so the repeats stay on B's beat.
     */
    fun applyTools(p: ForkV2Planner.Plan, t: Tools) {
        t.build?.let { u ->
            val c = buildCurves(p.durationSec, u)
            p.curves?.out?.get("rate")?.let { c.out["rate"] = it }
            p.curves?.`in`?.get("rate")?.let { c.`in`["rate"] = it }
            p.mixInTrackTime = u.mixIn
            p.cuesOut = u.cues
            p.trim = u.trim
            p.clash = u.clash
            p.curves = c
            p.preset = "custom"
            p.tools = Applied(listOf("build", "echoTail"), listOf(u.why, "an echo over the drop"), null, null, null, false, build = true)
            return
        }
        val moves = ArrayList<String>()
        val why = ArrayList<String>()
        val D = p.durationSec
        val pg = p.glide
        val G = if (pg != null) ForkV2Planner.glideSteps(pg.q, pg.beats, pg.beatOutSec) else null
        val endBeat = if (G != null && G.dur.isNotEmpty()) G.dur[G.dur.size - 1] else if (p.barSec > 0) p.barSec / 4 else p.beatSec
        val fs = t.fx?.let { ForkV2MixOverride.FX_SHAPES[it.first] }
        fun tailTime(s: ForkV2MixOverride.Companion.FxShape) =
            ForkV2MixOverride.fxTime(if (s.send == "echoSend") s.beats else 0.0, if (s.send == "delaySend") s.beats else 0.0, endBeat)
        var lanesSet: String? = null
        if (t.lane != null) {
            val lanes = (if (t.lane.first == "bassStart") BASS_START else ForkV2MixOverride.lanesOf(t.lane.first) ?: return).copyOf()
            if (t.fx != null) lanes[3] = t.fx.first
            if (t.looping != null) lanes[4] = t.looping.first
            val pc = ForkV2MixOverride.namedCurves(lanes, D, p.beatSec, if (p.swapMoved == ForkV2Planner.FOR_THE_BASS) p.swapAt else 0.5) ?: return
            // the preset's gain, shelves and filters; the planner's tempo stays (editor.md §9)
            p.curves?.let { cur ->
                cur.out["rate"]?.let { pc.out["rate"] = it }
                cur.`in`["rate"]?.let { pc.`in`["rate"] = it }
            }
            if (fs != null) pc.fxTime = tailTime(fs)
            p.curves = pc
            p.preset = if (t.lane.first == "bassStart") "custom" else t.lane.first
            moves += t.lane.first
            why += t.lane.second
            lanesSet = t.lane.first
        } else {
            val c = p.curves ?: return
            if (fs != null) {
                c.out[fs.send] = Array(fs.curve.size) { k -> doubleArrayOf(r6(fs.curve[k][0] * D), fs.curve[k][1]) }
                c.fxTime = tailTime(fs)
            }
            if (t.looping != null) c.loopBeats = ForkV2MixOverride.LOOP_BEATS[t.looping.first] ?: 0
        }
        if (t.fx != null) {
            moves += tailMove(t.fx.first)
            why += t.fx.second
        }
        if (t.looping != null) {
            p.loopSec = (ForkV2MixOverride.LOOP_BEATS[t.looping.first] ?: 0) * p.beatSec
            moves += "looping"
            why += t.looping.second
        }
        if (t.cue != null) {
            p.cuesIn = arrayOf(t.cue.first.copyOf())
            moves += "cue"
            why += t.cue.second
        }
        if (moves.isNotEmpty()) p.tools = Applied(moves, why, lanesSet, t.fx?.first, t.looping?.first, t.cue != null)
    }

    /** A tail's move as the rotation counts it (rule 8). */
    internal fun tailMove(fx: String): String = if (ForkV2MixOverride.FX_SHAPES[fx]?.send == "reverbSend") "reverbTail" else "echoTail"

    private fun or0(v: Double) = if (v.isNaN()) 0.0 else v

    private fun r3(v: Double): Double = jround(v * 1e3) / 1e3

    private fun r6(v: Double): Double = jround(v * 1e6) / 1e6
}
