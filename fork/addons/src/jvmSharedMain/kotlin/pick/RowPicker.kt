/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.pick

import org.simpmusic.fork.addons.Song
import org.simpmusic.fork.addons.match.TrackMatcher
import org.simpmusic.fork.addons.protocol.SearchRow
import kotlin.math.abs

internal data class RefusedRow(val id: String, val why: String)

/** @param open the rows to ask a stream for, best first. */
internal class Picked(val open: List<SearchRow>, val refused: List<RefusedRow>)

/** Which of an addon's rows to open for a song (rulebook §7). */
internal object RowPicker {
    const val MAX_READ = 15
    private const val MAX_OPEN = 3
    private const val PREFER_SEC = 3
    private const val DOWNLOAD_SLACK_SEC = 2.0
    private const val PREVIEW_MAX_SEC = 35
    private const val PREVIEW_SONG_SEC = 45
    private const val MAX_SLACK_SEC = 10.0

    fun slack(wantedSec: Double, forDownload: Boolean): Double =
        if (forDownload) DOWNLOAD_SLACK_SEC else wantedSec.coerceIn(0.0, MAX_SLACK_SEC)

    /** @param atmos pick from the Atmos rows, of which one is opened, and not from the stereo ones. */
    fun pick(all: List<SearchRow>, song: Song, slackSec: Double, atmos: Boolean = false): Picked {
        val refused = mutableListOf<RefusedRow>()
        val songSec = song.durationSec?.takeIf { it > 0 }
        fun offBy(row: SearchRow): Double? = if (songSec == null || row.durationSec == null) null else abs(row.durationSec - songSec)

        val usable = all.take(MAX_READ).filter { it.id.isNotEmpty() && it.title.isNotEmpty() }.filter { row ->
            val why = when {
                row.atmos != atmos -> if (atmos) "not atmos" else "atmos"
                songSec != null && songSec > PREVIEW_SONG_SEC && row.durationSec != null && row.durationSec <= PREVIEW_MAX_SEC -> "preview"
                else -> null
            }
            if (why != null) refused += RefusedRow(row.id, why)
            why == null
        }
        val isrc = Isrc.of(song.isrc)
        // An Atmos mix is not refused for sounding different, so a wrong code would play: its title has to fit as well.
        val (sameCode, others) = usable.partition {
            isrc != null && it.isrc == isrc && (!atmos || TrackMatcher.ranked(listOf(it), song).isNotEmpty())
        }
        val matched = TrackMatcher.ranked(others, song)
        others.filter { it !in matched }.forEach { refused += RefusedRow(it.id, "not this song") }

        val (fitting, wrongLength) = (sameCode + matched).partition { (offBy(it) ?: 0.0) <= slackSec }
        wrongLength.forEach { refused += RefusedRow(it.id, "length") }
        val (near, far) = fitting.partition { row -> offBy(row).let { it != null && it <= PREFER_SEC } }
        return Picked(cachedFirst(near + far).take(if (atmos) 1 else MAX_OPEN), refused)
    }

    /** Where two rows are the same recording at the same tier, the one its service already holds goes first. */
    private fun cachedFirst(rows: List<SearchRow>): List<SearchRow> {
        val out = rows.toMutableList()
        rows.indices.groupBy { i -> rows[i].isrc?.let { it to rows[i].tier } }.forEach { (key, places) ->
            if (key != null && places.size > 1) {
                places.zip(places.sortedByDescending { rows[it].cached == true }).forEach { (to, from) -> out[to] = rows[from] }
            }
        }
        return out
    }
}
