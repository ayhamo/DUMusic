/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
