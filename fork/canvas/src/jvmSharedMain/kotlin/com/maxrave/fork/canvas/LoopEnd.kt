package com.maxrave.fork.canvas

import kotlin.math.abs

/**
 * Decides where a loop ends from its real frames: on a cut, so the jump back looks like one more cut, and never over
 * flashing pictures (WCAG 2.3.1: more than three flashes in a second). Follows Prism's ClipRefine (GPL-3.0), changed for MusicFork, 2026.
 */
internal object LoopEnd {
    private const val MIN_LOOP_MS = 5_000L
    private const val MAX_LOOP_MS = 9_000L
    private const val CUT = 22f
    private const val FLASH_AREA = 0.25f
    private const val FLASH_STEP = 26
    private const val FLASH_CHANGES = 7

    private fun change(a: IntArray, b: IntArray): Float {
        var sum = 0L
        for (i in a.indices) sum += abs(a[i] - b[i])
        return sum / a.size.toFloat()
    }

    /** The times of the first frame after each cut (a lone large change, not movement or a dissolve). */
    fun cuts(frames: List<IntArray>, times: LongArray): List<Long> {
        val out = ArrayList<Long>()
        if (frames.size < 3) return out
        val d = FloatArray(frames.size)
        for (i in 1 until frames.size) d[i] = change(frames[i - 1], frames[i])
        for (i in 1 until frames.size) {
            val before = if (i > 1) d[i - 1] else 0f
            val after = if (i + 1 < frames.size) d[i + 1] else 0f
            if (d[i] >= CUT && d[i] >= 3 * maxOf(maxOf(before, after), 2f)) out += times[i]
        }
        return out
    }

    /** 7 changes of direction within a second among flashes over a quarter of the picture (frames before [untilMs]). */
    fun flashing(frames: List<IntArray>, times: LongArray, untilMs: Long): Boolean {
        val at = ArrayList<Long>()
        val up = ArrayList<Boolean>()
        var i = 1
        while (i < frames.size && times[i] < untilMs) {
            val a = frames[i - 1]
            val b = frames[i]
            var cells = 0
            var sum = 0
            for (k in a.indices) {
                val step = b[k] - a[k]
                if (abs(step) >= FLASH_STEP) {
                    cells++
                    sum += step
                }
            }
            if (cells >= a.size * FLASH_AREA && sum != 0) {
                at += times[i]
                up += sum > 0
            }
            i++
        }
        for (s in at.indices) {
            var changes = 1
            var last = up[s]
            var j = s + 1
            while (j < at.size && at[j] - at[s] <= 1000) {
                if (up[j] != last) {
                    changes++
                    last = up[j]
                }
                j++
            }
            if (changes >= FLASH_CHANGES) return true
        }
        return false
    }

    /**
     * Where the loop ends (ms from the clip's start): on the last cut leaving it
     * 5 to 9 s long, else 8 s or where the frames end; moved to earlier cuts (5 s or more) while it
     * flashes. -1 when it still flashes.
     */
    fun end(frames: List<IntArray>, times: LongArray, framesEndMs: Long): Long {
        val cuts = cuts(frames, times)
        var end = -1L
        for (c in cuts) if (c in MIN_LOOP_MS..MAX_LOOP_MS && c <= framesEndMs) end = c
        if (end < 0) end = maxOf(1L, minOf(WINDOW_MS, framesEndMs))
        while (flashing(frames, times, end)) {
            var earlier = -1L
            for (c in cuts) if (c < end && c >= MIN_LOOP_MS) earlier = c
            if (earlier < 0) return -1
            end = earlier
        }
        return end
    }
}
