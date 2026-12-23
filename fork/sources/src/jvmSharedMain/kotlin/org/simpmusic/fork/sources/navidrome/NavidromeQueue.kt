/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.navidrome

import org.simpmusic.fork.sources.ServerQueue
import org.simpmusic.fork.sources.emby.epochMs
import org.simpmusic.fork.sources.itemOf
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SavedPlace
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.subsonic.api.ResumeApi

/** The one queue the server keeps for an account, whichever app saved it. */
internal class NavidromeQueue(
    private val source: NavidromeSource,
    private val api: ResumeApi,
    private val items: NavidromeItems,
) : ServerQueue {
    override suspend fun read(): SavedPlace? = translated {
        api.playQueue()?.let { queue ->
            val songs = queue.songs.map(items::song)
            // A song that was deleted since is missing from the list, and its second means nothing for another one.
            val at = songs.indexOfFirst { it.key.item == queue.current }
            SavedPlace(songs, at.coerceAtLeast(0), if (at < 0) 0 else queue.positionMs, queue.changed?.let(::epochMs), queue.changedBy)
        }
    }

    override suspend fun save(songs: List<SourceKey>, current: SourceKey, positionMs: Long) = translated {
        api.savePlayQueue(songs.map { source.itemOf(it, ItemKind.Song) }, source.itemOf(current, ItemKind.Song), positionMs)
    }
}
