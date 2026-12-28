/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.common.SPONSOR_BLOCK_MIN_SEGMENT_SECONDS
import com.maxrave.domain.data.model.mediaService.SponsorSkipSegments
import com.maxrave.domain.fork.MusicEnd
import com.maxrave.domain.fork.TransitionStudio

/**
 * SponsorBlock beside our mixes. While Automix is on, nothing is skipped in a mix nor in the part it brought a song in
 * at, a skip waits for a second of steady play, and a part to skip at the song's end is told to the planner as its end.
 * With Automix off, SimpMusic skips as it always did.
 */
internal class MixedSkips(
    private val studio: () -> TransitionStudio? = { TransitionStudio.instance.takeIf { MusicEnd.automixOn } },
    private val tellEnd: (id: String, sec: Double?) -> Unit = MusicEnd::tell,
    private val isMixLater: (id: String) -> Boolean = { MusicEnd.mixedLater == it },
) {
    private var song: String? = null
    private var last = 0.0
    private var steady = 0.0

    /** The song a mix brought in, and where in it the mix ended: the parts around there are left alone. */
    private var broughtIn: String? = null
    private var cameAt: Double? = null

    /** What of [all] is skipped; null while that isn't known. None are when [categories] is null. */
    fun parts(
        all: List<SponsorSkipSegments>?,
        categories: Set<String>?,
    ): List<SponsorSkipSegments>? =
        if (categories == null) {
            emptyList()
        } else {
            all?.filter { it.category in categories && it.segment[1] - it.segment[0] >= SPONSOR_BLOCK_MIN_SEGMENT_SECONDS }
        }

    /** Asked at every step of song [id], which is at [percent] of its [durationMs]. [parts]: as [parts] gives them. */
    fun maySkip(
        id: String?,
        percent: Float,
        durationMs: Long,
        parts: List<SponsorSkipSegments>?,
    ): Boolean {
        val studio = studio()
        if (studio == null || id == null || durationMs <= 0) {
            forget()
            return true
        }
        studio.heard()?.let {
            broughtIn = it.to
            return false
        }
        val end = parts?.let { endOf(it, durationMs / 1000.0) }
        tellEnd(id, end) // taken back while the parts aren't known: as the songs change, one step may have told the last song's
        if (id != song) {
            forget(keep = id)
            song = id
        }
        val at = percent / 100.0 * durationMs
        if (at < START_MS && last > PLAYED_MS) { // started over
            broughtIn = null
            cameAt = null
        }
        val step = at - last
        steady = if (step >= 0 && step < JUMP_MS) steady + step else 0.0
        last = at
        if (broughtIn == id && cameAt == null) cameAt = at
        if (broughtIn != id && steady >= STEADY_MS) broughtIn = null // that mix was given up
        if (end != null && at >= end * 1000 && isMixLater(id)) return false // the user placed the mix in this part
        val came = cameAt

        fun SponsorSkipSegments.holds(ms: Double) = ms / durationMs in segment[0] / videoDuration..segment[1] / videoDuration
        return steady >= STEADY_MS && (came == null || parts.orEmpty().none { it.holds(came) && it.holds(at) })
    }

    private fun forget(keep: String? = null) {
        song = null
        last = 0.0
        steady = 0.0
        cameAt = null
        if (broughtIn != keep) broughtIn = null
    }

    /** Where the part begins that runs to the end of the song. The parts of a song just left are of another length. */
    private fun endOf(
        parts: List<SponsorSkipSegments>,
        seconds: Double,
    ): Double? =
        parts
            .filter { it.videoDuration in seconds - SAME_SEC..seconds + SAME_SEC && it.segment[1] >= it.videoDuration - SAME_SEC && it.segment[0] > seconds / 2 }
            .minOfOrNull { it.segment[0] }

    private companion object {
        const val STEADY_MS = 1000.0

        /** A longer step isn't play but a jump. */
        const val JUMP_MS = 3000.0
        const val START_MS = 1500.0
        const val PLAYED_MS = 5000.0
        const val SAME_SEC = 2.0
    }
}
