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
package org.simpmusic.fork.ownmusic.kept

import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong

/** What a source answered for a kept list. Only when it is [complete] does a song missing in it mean it was removed. */
internal class ReadList(
    val title: String,
    val subtitle: String,
    val cover: SourceKey?,
    val songs: List<SourceSong>,
    val complete: Boolean,
)

internal suspend fun MusicSource.read(key: SourceKey): ReadList = when (key.kind) {
    ItemKind.Song -> song(key).let { ReadList(it.title, it.artists.joinToString(", ") { by -> by.name }, it.cover, listOf(it), complete = true) }
    ItemKind.Album -> album(key).let { page ->
        val album = page.album
        ReadList(album.name, album.artists.joinToString(", ") { it.name }, album.cover, page.songs, isComplete(page.songs, album.songCount))
    }
    ItemKind.Playlist -> readPlaylist(key)
    else -> throw SourceException(Problem.NotSupported, "Only songs, albums and playlists can be kept")
}

private suspend fun MusicSource.readPlaylist(key: SourceKey): ReadList {
    val api = playlists ?: throw SourceException(Problem.NotFound, "That playlist isn't there any more")
    val playlist = api.all().find { it.key == key } ?: throw SourceException(Problem.NotFound, "That playlist isn't there any more")
    val songs = ArrayList<SourceSong>()
    var total: Int? = null
    var page: Page? = Page(limit = 500)
    while (page != null) {
        val part = api.songs(key, page)
        songs += part.items
        total = listOfNotNull(total, part.total).minOrNull()
        page = part.next
    }
    return ReadList(playlist.name, info.name, playlist.cover, songs, isComplete(songs, total ?: playlist.songCount))
}

/** [count] is what the source says there are. A source that is still looking through its files can't know yet. */
private fun MusicSource.isComplete(songs: List<SourceSong>, count: Int?): Boolean {
    if (scan?.progress?.value?.running == true) return false
    return if (count == null) songs.isNotEmpty() else songs.size >= count
}
