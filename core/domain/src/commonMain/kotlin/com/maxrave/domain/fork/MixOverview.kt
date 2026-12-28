/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.data.model.browse.album.Track

/** What the overview shows of a pair of the queue. [to] is null when nothing comes next. */
class MixOverview(
    val from: Song,
    val to: Song?,
    /** Null while there is nothing to draw. */
    val picture: TransitionPicture?,
    /** Why the mix can't be planned, in English. */
    val fault: String?,
    val heard: Boolean,
    /** How many pairs lie before this one. */
    val steps: Int,
    val last: Boolean,
    /** Also known without a [picture]. */
    val edited: Boolean,
    val canUndo: Boolean,
    /** Of the first of the two that isn't analysed yet; [ofNext]: the second one's. */
    val progress: AnalysisProgress?,
    val ofNext: Boolean,
    val queue: QueueAnalysis?,
    val unsaved: MixesUnsaved? = null,
    /** How far the mix that is [heard] is, asked anew each time. A song's own second can't tell: a loop goes back. */
    private val now: () -> Double? = { null },
) {
    class Song(val track: Track, val facts: SongFacts?)

    val pair: SongPair? = to?.let { SongPair(from.track.videoId, it.track.videoId) }

    val heardSec: Double? get() = if (heard) now() else null

    /** Where the player is, in seconds from the mix's start, with [playing] at [second]; null when that is neither song. */
    fun at(playing: String?, second: Double): Double? =
        when {
            picture == null || picture.overview.passed || steps > 0 || playing == null -> null
            playing == from.track.videoId -> (second - picture.fromSec) / picture.overview.from.rate
            heard && playing == to?.track?.videoId -> heardSec ?: ((second - picture.toSec) / picture.overview.to.rate)
            else -> null
        }

    /** Whether the mix is what is heard, with the player at [at]. */
    fun isHeard(at: Double?): Boolean = heard || (picture != null && at != null && at in 0.0..picture.seconds)
}

/** What the Automix button says comes next. */
enum class MixOutlook { NOTHING_PLAYS, NOTHING_NEXT, NOT_ANALYSED, PLANNED, MIXING }
