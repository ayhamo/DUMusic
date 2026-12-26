package com.maxrave.fork.canvas

import kotlin.math.abs
import kotlin.math.roundToInt

/** One synced lyric line. */
data class TimedLine(
    val timeMs: Long,
    val text: String,
)

/** Where a song's best part is: the listener's own, else what people replay most, else the chorus. Follows Prism's BestPart (GPL-3.0), changed for DUMusic, 2026. */
object BestPart {
    private const val SKIP_HEAD_MS = 5_000L
    private const val SKIP_TAIL_MS = 30_000L
    private const val MIN_SONG_MS = 60_000L
    private const val MIN_RISE = 0.08
    private const val MIN_LIFT = 0.03
    private const val TREND_HALF_MS = 45_000.0
    private const val TREND_FLOOR = 0.05

    /** The found part, snapped to a lyric line. Null when neither the curve nor the lyrics say anything. */
    fun find(
        mostReplayedMs: Long?,
        lines: List<TimedLine>,
        durationMs: Long,
    ): Long? {
        val raw = mostReplayedMs ?: chorusMs(lines, durationMs) ?: return null
        val starts = lines.filter { it.timeMs >= 0 && it.text.isNotBlank() }.map { it.timeMs }
        return if (starts.isEmpty()) raw else snap(raw, starts)
    }

    /** The button shows until here: while the part is still 3 s ahead, and only early in the song or soon after it was found. */
    fun buttonUntilMs(
        startMs: Long,
        knownAtMs: Long,
    ): Long = minOf(startMs - 3_000, maxOf(30_000L, knownAtMs + 15_000).coerceAtMost(45_000))

    fun showButton(
        atMs: Long,
        startMs: Long,
        knownAtMs: Long,
    ): Boolean = atMs < buttonUntilMs(startMs, knownAtMs)

    /** Where the seek bar's mark sits (0..1). None at the very edges. */
    fun markAt(
        startMs: Long?,
        durationMs: Long,
    ): Float? = if (startMs == null || durationMs <= 0) null else (startMs.toFloat() / durationMs).takeIf { it in 0.01f..0.99f }

    /**
     * Where the curve rises to its peak: each moment of a smoothed curve against the median
     * of the curve about 45 s either side (segment 0 left out); the biggest rise as a share over that
     * trend (at least 0.05) wins, ties to the earlier, between max(5 s, 2 segments) and 30 s before the
     * end. None under a rise of 0.08 or a lift of 0.03, nor in a song under 60 s or a curve under 10
     * segments. Pulled back over the segments rising at least half as much, then forward to the first
     * raw segment that does. -1 when none.
     */
    fun peakMs(intensity: DoubleArray, segmentMs: Long, durationMs: Long): Long {
        val n = intensity.size
        val duration = if (durationMs > 0) durationMs else segmentMs * n
        if (duration < MIN_SONG_MS || n < 10 || segmentMs <= 0) return -1
        val half = maxOf(1, (4_500.0 / segmentMs).roundToInt())
        val smooth = DoubleArray(n)
        val trend = DoubleArray(n)
        for (i in 0 until n) {
            var sum = 0.0
            var c = 0
            for (j in maxOf(0, i - half)..minOf(n - 1, i + half)) {
                sum += intensity[j]
                c++
            }
            smooth[i] = sum / c
        }
        val wide = maxOf(3, (TREND_HALF_MS / segmentMs).roundToInt())
        for (i in 0 until n) {
            val w = smooth.copyOfRange(maxOf(1, i - wide), minOf(n - 1, i + wide) + 1)
            w.sort()
            trend[i] = w[w.size / 2]
        }
        val head = maxOf(SKIP_HEAD_MS, 2 * segmentMs)
        fun candidate(i: Int) = i >= 0 && i * segmentMs >= head && i * segmentMs <= duration - SKIP_TAIL_MS
        fun rise(v: Double, t: Double) = v / maxOf(t, TREND_FLOOR) - 1
        var peak = -1
        for (i in 0 until n) {
            if (candidate(i) && (peak < 0 || rise(smooth[i], trend[i]) > rise(smooth[peak], trend[peak]))) peak = i
        }
        if (peak < 0) return -1
        val top = rise(smooth[peak], trend[peak])
        if (top < MIN_RISE || smooth[peak] - trend[peak] < MIN_LIFT) return -1
        val floor = top * 0.5
        var start = peak
        while (candidate(start - 1) && rise(smooth[start - 1], trend[start - 1]) >= floor) start--
        var jump = start
        for (i in start..peak) {
            if (rise(intensity[i], trend[i]) >= floor) {
                jump = i
                break
            }
        }
        return jump * segmentMs
    }

    /**
     * The earliest line of the most repeated lyric (and the lines of
     * that block before it, at most 4), from line-synced [lines]. Null when nothing repeats, with
     * fewer than 4 timed lines, or in a song under a minute.
     */
    fun chorusMs(lines: List<TimedLine>, durationMs: Long): Long? {
        if (durationMs in 1 until MIN_SONG_MS) return null
        val timed = lines.filter { it.timeMs >= 0 && it.text.isNotBlank() }
        if (timed.size < 4) return null
        val keys = timed.map { normalize(it.text) }
        val counts = keys.filter { it.length >= 4 }.groupingBy { it }.eachCount()
        val most = counts.values.maxOrNull() ?: return null
        if (most < 2) return null
        val limit = if (durationMs > 0) durationMs - SKIP_TAIL_MS else Long.MAX_VALUE
        val first = keys.indices.firstOrNull { i -> counts[keys[i]] == most && timed[i].timeMs >= SKIP_HEAD_MS && timed[i].timeMs <= limit } ?: return null
        var start = first
        while (start - 1 >= 0 && (counts[keys[start - 1]] ?: 0) >= 2 && (counts[keys[start - 1]] ?: 0) >= most - 1 &&
            timed[start - 1].timeMs >= SKIP_HEAD_MS && first - start < 4
        ) start--
        return timed[start].timeMs
    }

    /** A song's beat grid: its tempo, whether it holds, and the first beat. */
    data class Tempo(
        val bpm: Double,
        val steady: Boolean,
        val firstBeatMs: Long,
    )

    /**
     * [targetMs] pulled to a lyric line that begins near it (up to 4 s before or 1.5 s after), 250 ms ahead of the
     * line; else to the bar before it on a steady beat; else a second before.
     */
    fun snap(targetMs: Long, lineStarts: List<Long>, tempo: Tempo? = null): Long {
        lineStarts.filter { it in (targetMs - 4_000)..(targetMs + 1_500) }
            .minByOrNull { abs(it - targetMs) + if (it > targetMs) 1_500 else 0 }
            ?.let { return (it - 250).coerceAtLeast(0) }
        if (tempo != null && tempo.bpm > 0 && tempo.steady && tempo.firstBeatMs >= 0) {
            val bar = 4 * 60_000.0 / tempo.bpm
            val bars = ((targetMs - tempo.firstBeatMs) / bar).toLong()
            if (bars >= 0) return (tempo.firstBeatMs + bars * bar).toLong()
        }
        return (targetMs - 1_000).coerceAtLeast(0)
    }

    private fun normalize(text: String) = text.lowercase().filter { it.isLetterOrDigit() }
}
