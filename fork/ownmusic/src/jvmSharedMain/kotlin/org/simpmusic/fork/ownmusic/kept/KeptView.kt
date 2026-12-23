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
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.library.songListSource
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourcePlaylist

/** Shows a source as if it had only what is kept of it, which needs no network. */
class KeptView(private val kept: KeptMusic, private val offline: () -> Boolean) {
    /** What to browse in place of [source] right now. */
    fun of(source: MusicSource): MusicSource =
        if (offline() && source.info.kind != SourceKind.Device) keptOf(source) else source

    fun keptOf(source: MusicSource): MusicSource {
        val lists = kept.all.value.filter { it.key.source == source.info.id }
        val songs = lists.flatMap { it.wanted }.distinctBy { it.key }.filter { kept.has(it.key) }
        val here = songs.mapTo(HashSet()) { it.key }
        val playlists = lists.filter { it.key.kind == ItemKind.Playlist }.map { list ->
            val there = list.songs.filter { it.key in here && it.key !in list.without }
            SourcePlaylist(list.key, list.title, there.size, list.cover) to there
        }
        return songListSource(source, songs, playlists)
    }
}
