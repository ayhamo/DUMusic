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

import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Playlists
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.StreamQuality
import org.simpmusic.fork.sources.model.Listing
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourcePlaylist
import org.simpmusic.fork.sources.model.SourceSong
import org.simpmusic.fork.sources.notFound

/** [whole] with nothing in it but [songs] and [lists], browsed without asking [whole] for anything but bytes. */
fun songListSource(whole: MusicSource, songs: List<SourceSong>, lists: List<Pair<SourcePlaylist, List<SourceSong>>>): MusicSource =
    SongListSource(whole, SongLibrary(whole.info.id, songs), lists)

private class SongListSource(
    private val whole: MusicSource,
    private val library: SongLibrary,
    private val lists: List<Pair<SourcePlaylist, List<SourceSong>>>,
) : LibrarySource() {
    override val info get() = whole.info

    override suspend fun library() = library

    override suspend fun check() = whole.check()

    override suspend fun stream(song: SourceKey, quality: StreamQuality): MediaLocation = whole.stream(song, quality)

    override suspend fun cover(cover: SourceKey, sizePx: Int?): MediaLocation = whole.cover(cover, sizePx)

    override val playlists: Playlists? = if (whole.playlists == null) null else object : Playlists {
        override suspend fun all(): List<SourcePlaylist> = lists.map { it.first }

        override suspend fun songs(playlist: SourceKey, page: Page): Listing<SourceSong> =
            Listing.cut(lists.find { it.first.key == playlist }?.second ?: throw notFound("playlist"), page)
    }
}
