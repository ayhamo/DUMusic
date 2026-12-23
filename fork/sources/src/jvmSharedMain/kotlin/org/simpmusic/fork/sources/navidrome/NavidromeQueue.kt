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
