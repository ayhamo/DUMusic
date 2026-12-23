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
package org.simpmusic.fork.ownmusic

import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.PlaylistEditor
import org.simpmusic.fork.sources.Playlists
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourcePlaylist
import org.simpmusic.fork.sources.model.SourceSong

/**
 * Changes playlists on the user's servers. A change is worked out from the whole list as the server has
 * it now, and only made when that still is what the user saw. Throws a [SourceException] when it isn't.
 */
class OwnPlaylists(private val sourceOf: suspend (SourceKey) -> MusicSource?) {
    /** Whether the source of [song] keeps playlists that can be changed. */
    suspend fun canEdit(song: SourceKey): Boolean = sourceOf(song)?.playlists?.editor != null

    /** The playlists [song] could go into: those of its own source that may be changed. */
    suspend fun forSong(song: SourceKey): List<SourcePlaylist> = lists(song).all().filter { it.editable }

    suspend fun create(name: String, song: SourceKey) {
        editor(song).create(name, listOf(song))
    }

    /** False when the playlist already has [song]. */
    suspend fun add(playlist: SourceKey, song: SourceKey): Boolean {
        if (songs(playlist).any { it.key == song }) return false
        editor(playlist).add(playlist, listOf(song))
        return true
    }

    /** All songs of [playlist], however many. */
    suspend fun songs(playlist: SourceKey): List<SourceSong> {
        val lists = lists(playlist)
        val all = mutableListOf<SourceSong>()
        var page: Page? = Page(limit = PART)
        while (page != null) lists.songs(playlist, page).let { all += it.items; page = it.next }
        return all
    }

    /** Takes out the song at [position] of [page], which may not have loaded all of them yet. */
    suspend fun remove(page: OwnPage, position: Int) {
        val seen = page.songs.map { it.key }
        val now = songs(page.key).map { it.key }
        val same = if (page.next == null) now == seen else now.take(seen.size) == seen
        if (!same || position !in seen.indices) throw changed()
        editor(page.key).remove(page.key, setOf(position))
    }

    /** Puts the songs, all of which were [seen], in the order [wanted]. */
    suspend fun reorder(playlist: SourceKey, seen: List<SourceKey>, wanted: List<SourceKey>) {
        if (wanted == seen) return
        if (songs(playlist).map { it.key } != seen) throw changed()
        editor(playlist).reorder(playlist, wanted)
    }

    suspend fun delete(playlist: SourceKey) = editor(playlist).delete(playlist)

    private suspend fun lists(key: SourceKey): Playlists {
        val source = sourceOf(key) ?: throw SourceException(Problem.Login, "This source was removed, or needs you to sign in again")
        return source.playlists ?: throw cantEdit()
    }

    private suspend fun editor(key: SourceKey): PlaylistEditor = lists(key).editor ?: throw cantEdit()

    private fun cantEdit() = SourceException(Problem.NotSupported, "This source has no playlists that can be changed")

    private fun changed() = SourceException(Problem.Changed, "That playlist was changed somewhere else meanwhile. Open it again and retry")

    private companion object {
        const val PART = 500
    }
}
