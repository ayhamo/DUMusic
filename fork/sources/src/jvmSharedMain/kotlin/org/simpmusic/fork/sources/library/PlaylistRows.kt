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
package org.simpmusic.fork.sources.library

import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.Listing
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.everything

/** One place in a server's playlist. [id] names the place, so a song that is there twice has two. [song] is null for a film. */
internal class PlaylistRow(val id: String, val song: String?)

/** Puts the row [id] at [index]; [after] is the row that then comes before it, null at the top. */
internal data class RowMove(val id: String, val index: Int, val after: String?)

/** Every row, or an error: a change worked out from a part of a list could harm the rest. */
internal suspend fun allRows(load: suspend (Page) -> Listing<PlaylistRow>): List<PlaylistRow> {
    var total: Int? = null
    val rows = everything { page -> load(page).also { total = it.total } }
    if (rows.size < (total ?: 0)) throw SourceException(Problem.Server, "The server gave only a part of that playlist, so nothing was changed")
    return rows
}

/** The rows of the songs at [positions], which count songs only, as `Playlists.songs` does. */
internal fun List<PlaylistRow>.at(positions: Set<Int>): List<String> {
    val songs = filter { it.song != null }
    if (positions.any { it !in songs.indices }) throw playlistChanged()
    return positions.sorted().map { songs[it].id }
}

/** The moves, one after the other, that bring the songs in the order [wanted]. What isn't a song keeps its place. */
internal fun List<PlaylistRow>.movesTo(wanted: List<String>): List<RowMove> {
    if (mapNotNull { it.song }.sorted() != wanted.sorted()) throw playlistChanged()
    val rowsOf = filter { it.song != null }.groupBy { it.song }.mapValues { (_, rows) -> ArrayDeque(rows) }
    val songs = wanted.map { rowsOf.getValue(it).removeFirst().id }.iterator()
    val target = map { if (it.song == null) it.id else songs.next() }

    val now = mapTo(mutableListOf()) { it.id }
    val moves = mutableListOf<RowMove>()
    for (i in target.indices) {
        while (now[i] != target[i]) {
            // One song dragged down is one move, not one for each song it passed.
            val down = now[i + 1] == target[i]
            val row = if (down) now[i] else target[i]
            val index = if (down) target.indexOf(row) else i
            now.remove(row)
            now.add(index, row)
            moves += RowMove(row, index, now.getOrNull(index - 1))
        }
    }
    return moves
}

internal fun playlistChanged() = SourceException(Problem.Changed, "That playlist was changed somewhere else meanwhile. Open it again and retry")
