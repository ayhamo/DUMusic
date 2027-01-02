package com.maxrave.fork.canvas

import kotlin.math.abs

/** Frames are judged as small grey pictures, this many cells wide and high. */
internal const val W = 32
internal const val H = 18
internal const val WINDOW_MS = 8_000L

/**
 * Picks the part of a video to loop from its storyboard (YouTube's preview pictures): never a still upload, some
 * movement but not frantic, not dark, away from the intro and the credits, and near the part people replay.
 * Follows Prism's FrameJudge (GPL-3.0), changed for DUMusic, 2026. The integer divisions are deliberate: the shared cases pin their edges.
 */
internal object StoryboardJudge {
    private const val HEAD_MS = 12_000L
    private const val TAIL_MS = 15_000L
    private const val BLACK = 24
    private const val LIT = 48
    private const val BAR_SHARE = 0.9
    private const val STRIP_APART = 2
    private const val STEP_MOVE = 3.0
    private const val STILL_SHARE = 0.6
    private const val WINDOW_STILL_SHARE = 0.75
    private const val IDEAL_MOVE = 18.0
    private const val FRANTIC_MOVE = 60.0
    private const val DARK = 16.0
    private const val BRIGHT = 64.0
    private const val CROP_SHARE = 0.32
    private const val CROP_LEAD = 1.15
    private const val PEAK_BEFORE_MS = 4_000L
    private const val PEAK_AFTER_MS = 8_000L
    private const val CHORUS_NEAR_MS = 10_000L
    private const val APART_MS = 15_000L
    private const val RUNNERS_UP = 4
    private const val GOOD_ENOUGH = 0.3

    /** One frame's grey values ([luma], [width] wide) inside x0, y0, w, h, averaged to W x H, row by row. */
    fun grid(luma: IntArray, width: Int, x0: Int, y0: Int, w: Int, h: Int): IntArray {
        val out = IntArray(W * H)
        for (cy in 0 until H) for (cx in 0 until W) {
            val ya = y0 + cy * h / H
            val yb = maxOf(ya + 1, y0 + (cy + 1) * h / H)
            val xa = x0 + cx * w / W
            val xb = maxOf(xa + 1, x0 + (cx + 1) * w / W)
            var sum = 0L
            var n = 0
            for (y in ya until yb) for (x in xa until xb) {
                sum += luma[y * width + x]
                n++
            }
            out[cy * W + cx] = if (n > 0) (sum / n).toInt() else 0
        }
        return out
    }


    /** Black bars baked into the picture: {left, top, right, bottom} as shares of the frame. A pair over half the picture counts as none. */
    fun bars(frames: List<IntArray>): FloatArray {
        val (left, top, right, bottom) = blackSides(frames) ?: return FloatArray(4)
        val across = left + right <= W / 2
        val down = top + bottom <= H / 2
        return floatArrayOf(
            if (across) left / W.toFloat() else 0f,
            if (down) top / H.toFloat() else 0f,
            if (across) right / W.toFloat() else 0f,
            if (down) bottom / H.toFloat() else 0f,
        )
    }

    /** A thin picture between two bars of about the same size that take more than half of the frame: a very wide film. */
    fun strip(frames: List<IntArray>): Boolean {
        val (left, top, right, bottom) = blackSides(frames) ?: return false
        return thin(left, right, W) || thin(top, bottom, H)
    }

    private fun thin(one: Int, other: Int, size: Int) = one + other > size / 2 && one + other < size && abs(one - other) <= STRIP_APART

    /** The black cells in from each edge: {left, top, right, bottom}. Null with too few lit frames to tell. */
    private fun blackSides(frames: List<IntArray>): IntArray? {
        val lit = frames.filter { f -> f.any { it >= LIT } }
        if (lit.size < 3) return null
        val need = lit.size * BAR_SHARE
        val col = BooleanArray(W) { x -> lit.count { f -> (0 until H).count { y -> f[y * W + x] <= BLACK } >= H * 9 / 10 } >= need }
        val row = BooleanArray(H) { y -> lit.count { f -> (0 until W).count { x -> f[y * W + x] <= BLACK } >= W * 9 / 10 } >= need }
        var left = 0
        var right = 0
        var top = 0
        var bottom = 0
        while (left < W && col[left]) left++
        while (right < W - left && col[W - 1 - right]) right++
        while (top < H && row[top]) top++
        while (bottom < H - top && row[H - 1 - bottom]) bottom++
        return intArrayOf(left, top, right, bottom)
    }

    /** The picture inside the bars, in cells: {x0, y0, x1, y1}. */
    fun area(bars: FloatArray): IntArray = intArrayOf(
        Math.round(bars[0] * W), Math.round(bars[1] * H), W - Math.round(bars[2] * W), H - Math.round(bars[3] * H),
    )

    private fun middle(a: IntArray): IntArray {
        val dx = Math.round((a[2] - a[0]) * 0.2).toInt()
        val dy = Math.round((a[3] - a[1]) * 0.2).toInt()
        return intArrayOf(a[0] + dx, a[1] + dy, maxOf(a[0] + dx + 1, a[2] - dx), maxOf(a[1] + dy + 1, a[3] - dy))
    }

    private fun diff(p: IntArray, q: IntArray, a: IntArray): Double {
        var sum = 0L
        for (y in a[1] until a[3]) for (x in a[0] until a[2]) sum += abs(p[y * W + x] - q[y * W + x])
        return sum / ((a[2] - a[0]) * (a[3] - a[1])).toDouble()
    }

    private fun mean(g: IntArray, a: IntArray): Double {
        var sum = 0L
        for (y in a[1] until a[3]) for (x in a[0] until a[2]) sum += g[y * W + x]
        return sum / ((a[2] - a[0]) * (a[3] - a[1])).toDouble()
    }


    /** A still upload: 60 % or more of the steps show no change (under 3) in the middle 60 % of the picture. */
    fun still(frames: List<IntArray>, bars: FloatArray): Boolean {
        if (frames.size < 2) return true
        val m = middle(area(bars))
        var n = 0
        for (i in 1 until frames.size) if (diff(frames[i - 1], frames[i], m) < STEP_MOVE) n++
        return n / (frames.size - 1).toDouble() >= STILL_SHARE
    }


    /** A scored window: [startMs] to [endMs], and its [score]. */
    data class Window(val startMs: Long, val endMs: Long, val score: Double)

    /** Every scoring ~8 s window, one per storyboard frame. */
    fun windows(frames: List<IntArray>, intervalMs: Long, lengthMs: Long, bars: FloatArray): List<Window> {
        val out = ArrayList<Window>()
        if (frames.size < 2 || intervalMs <= 0) return out
        val a = area(bars)
        val m = middle(a)
        val steps = maxOf(1, minOf((frames.size - 1).toLong(), Math.round(WINDOW_MS / intervalMs.toDouble())).toInt())
        val move = DoubleArray(frames.size - 1) { diff(frames[it], frames[it + 1], a) }
        val moveMid = DoubleArray(frames.size - 1) { diff(frames[it], frames[it + 1], m) }
        val light = DoubleArray(frames.size) { mean(frames[it], a) }
        val roomy = lengthMs >= HEAD_MS + TAIL_MS + 3 * WINDOW_MS
        for (i in 0..frames.size - 1 - steps) {
            val start = i * intervalMs
            val end = minOf(start + WINDOW_MS, lengthMs)
            val nearEnds = start < HEAD_MS || end > lengthMs - TAIL_MS
            if (nearEnds && roomy) continue
            var still = 0
            var motion = 0.0
            var bright = 0.0
            var dark = 0.0
            for (k in i until i + steps) {
                if (moveMid[k] < STEP_MOVE) still++
                motion += move[k]
            }
            if (still >= steps * WINDOW_STILL_SHARE) continue
            for (k in i..i + steps) {
                bright += light[k]
                if (light[k] < DARK) dark++
            }
            motion /= steps
            bright /= (steps + 1)
            dark /= (steps + 1)
            val moveScore = if (motion <= IDEAL_MOVE) motion / IDEAL_MOVE
            else 1 - 0.5 * minOf(1.0, (motion - IDEAL_MOVE) / (FRANTIC_MOVE - IDEAL_MOVE))
            val brightScore = maxOf(0.0, minOf(1.0, (bright - DARK) / (BRIGHT - DARK)))
            out += Window(start, end, moveScore * brightScore * (1 - dark) * (if (nearEnds) 0.5 else 1.0))
        }
        return out
    }

    /** Best first: the higher score, on a tie the earlier start (never the windows' order). */
    private fun better(w: Window, than: Window?): Boolean =
        than == null || w.score > than.score || w.score == than.score && w.startMs < than.startMs


    /**
     * The loop's window: the best near the "Most replayed" [peakMs] (one in the first 12 s is the
     * intro everyone replays: ignored), else near the [chorusMs], else in the middle third, each only
     * from windows scoring above 0 and at least 0.3 of the best; else the best anywhere. Null
     * without windows; [peakMs] and [chorusMs] null when unknown.
     */
    fun choose(windows: List<Window>, lengthMs: Long, peakMs: Long?, chorusMs: Long?): Window? {
        if (windows.isEmpty()) return null
        var top: Window? = null
        for (w in windows) if (better(w, top)) top = w
        val best = top!!
        var w: Window? = null
        if (peakMs != null && peakMs >= HEAD_MS) w = pick(windows, best, peakMs - PEAK_BEFORE_MS, peakMs + PEAK_AFTER_MS)
        if (w == null && chorusMs != null) w = pick(windows, best, chorusMs - CHORUS_NEAR_MS, chorusMs + CHORUS_NEAR_MS)
        if (w == null) w = pick(windows, best, lengthMs / 3, lengthMs * 2 / 3)
        return w ?: best
    }

    private fun pick(windows: List<Window>, top: Window, from: Long, to: Long): Window? {
        var b: Window? = null
        for (w in windows) {
            if (w.startMs in from..to && w.score > 0 && w.score >= top.score * GOOD_ENOUGH && better(w, b)) b = w
        }
        return b
    }

    /** Up to 4 other good parts' starts, best first, each 15 s from the chosen one and each other. */
    fun runnersUp(windows: List<Window>, chosenMs: Long): List<Long> {
        val scoring = windows.filter { it.score > 0 }
            .sortedWith { x, y -> if (better(x, y)) -1 else if (better(y, x)) 1 else 0 }
        val taken = mutableListOf(chosenMs)
        val out = ArrayList<Long>()
        for (w in scoring) {
            if (out.size >= RUNNERS_UP) break
            if (taken.any { abs(it - w.startMs) < APART_MS }) continue
            taken += w.startMs
            out += w.startMs
        }
        return out
    }

    /** What the storyboard says about a video that is not a still upload. */
    class Loop(
        val startMs: Long,
        val endMs: Long,
        val lengthMs: Long,
        val cropX: Float = 0.5f,
        val bars: FloatArray = FloatArray(4),
        val others: List<Long> = emptyList(),
    )

    /**
     * Bars, the still check, the windows, the chosen one and its crop.
     * Null for a still upload, also when every window is left out, and for a strip.
     */
    fun judge(frames: List<IntArray>, intervalMs: Long, lengthMs: Long, peakMs: Long?, chorusMs: Long?): Loop? {
        val length = maxOf(lengthMs, frames.size * intervalMs)
        val b = bars(frames)
        if (strip(frames) || still(frames, b)) return null
        val windows = windows(frames, intervalMs, length, b)
        val w = choose(windows, length, peakMs, chorusMs) ?: return null
        val first = (w.startMs / intervalMs).toInt()
        val last = minOf((frames.size - 1).toLong(), (w.endMs + intervalMs - 1) / intervalMs).toInt()
        return Loop(
            startMs = w.startMs,
            endMs = w.endMs,
            lengthMs = length,
            cropX = cropX(frames.subList(first, last + 1), b),
            bars = b,
            others = runnersUp(windows, w.startMs),
        )
    }

    /** The middle 8 s of a video with no preview frames: {startMs, endMs}. */
    fun noFrames(lengthMs: Long): LongArray {
        val window = minOf(WINDOW_MS, lengthMs)
        val start = maxOf(0L, (lengthMs - window) / 2)
        return longArrayOf(start, start + window)
    }


    /**
     * Where the crop sits across the picture inside the bars (0 left, 0.5 centred, 1 right): the
     * band of 0.32 of its width (what a full-height upright crop of a 16:9 picture keeps) holding
     * the most detail and movement, when it leads the centre by 1.15x; ties go nearer the centre.
     */
    fun cropX(frames: List<IntArray>, bars: FloatArray): Float {
        val a = area(bars)
        val aw = a[2] - a[0]
        if (frames.isEmpty() || aw < 4) return 0.5f
        val weight = DoubleArray(aw)
        for (i in frames.indices) {
            val f = frames[i]
            for (y in a[1] until a[3]) for (x in a[0] until a[2]) {
                val k = x - a[0]
                if (x + 1 < a[2]) {
                    val d = abs(f[y * W + x + 1] - f[y * W + x]).toDouble()
                    weight[k] += d / 2
                    weight[k + 1] += d / 2
                }
                if (i > 0) weight[k] += abs(f[y * W + x] - frames[i - 1][y * W + x]).toDouble()
            }
        }
        val band = maxOf(1, minOf(aw, Math.round(aw * CROP_SHARE).toInt()))
        val room = aw - band
        if (room <= 0) return 0.5f
        val centre = sum(weight, room / 2, band)
        var bestAt = room / 2
        var best = centre
        for (s in 0..room) {
            val v = sum(weight, s, band)
            if (v > best || v == best && abs(s * 2 - room) < abs(bestAt * 2 - room)) {
                best = v
                bestAt = s
            }
        }
        if (best <= centre * CROP_LEAD) return 0.5f
        return bestAt / room.toFloat()
    }

    private fun sum(w: DoubleArray, from: Int, n: Int): Double {
        var s = 0.0
        for (i in from until from + n) s += w[i]
        return s
    }
}
