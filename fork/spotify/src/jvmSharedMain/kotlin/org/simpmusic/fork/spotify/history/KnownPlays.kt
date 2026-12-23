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
package org.simpmusic.fork.spotify.history

import kotlin.math.abs

/**
 * Tells plays that were imported before from new ones.
 *
 * The same row in another download has the same id. The two kinds of download write a play's time differently, so
 * between them a play is the same when the song's name is and the times are within 90 seconds. Each known play stands
 * for one new play at most, so a short song heard twice in a row stays two plays.
 */
internal class KnownPlays(private val store: ImportedPlayStore) {
    private val taken = HashSet<String>()

    suspend fun newOnes(plays: List<ImportedPlay>): List<ImportedPlay> {
        if (plays.isEmpty()) return emptyList()
        val known = store.between(plays.minOf { it.endedAtMs } - WINDOW_MS, plays.maxOf { it.endedAtMs } + WINDOW_MS)
        val ids = known.mapTo(HashSet()) { it.id }
        val byName = known.groupBy { it.nameKey }
        return plays.filter { play -> ids.add(play.id) && !isInOtherDownload(play, byName[play.nameKey].orEmpty()) }
    }

    private fun isInOtherDownload(play: ImportedPlay, sameName: List<ImportedPlay>): Boolean {
        val twin = sameName
            .filter { it.toTheSecond != play.toTheSecond && it.id !in taken && abs(it.endedAtMs - play.endedAtMs) <= WINDOW_MS }
            .minByOrNull { abs(it.endedAtMs - play.endedAtMs) } ?: return false
        return taken.add(twin.id)
    }

    private companion object {
        const val WINDOW_MS = 90_000L
    }
}
