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
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SongOrder
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong
import java.util.Collections

/** Some songs of a radio, and the one the next part starts from. */
class MixPart(val songs: List<SourceSong>, val next: SourceKey)

/**
 * Radio from the user's own sources. A radio is known by the song it began with, and doesn't play the
 * same recording twice as long as the app runs.
 */
class OwnMixes(private val sourceOf: suspend (SourceKey) -> MusicSource?) {
    /** What each radio has given so far, the latest radios only. */
    private val given = Collections.synchronizedMap(
        object : LinkedHashMap<String, MutableSet<String>>() {
            override fun removeEldestEntry(eldest: Map.Entry<String, MutableSet<String>>) = size > RADIOS
        },
    )

    /** Whether [start] can begin with [item]. */
    suspend fun canStart(item: SourceKey): Boolean = sourceOf(item)?.mixes?.kinds?.contains(item.kind) == true

    /** Instant Mix. A song comes first in its own; null when the source knows nothing similar. */
    suspend fun start(from: SourceKey): MixPart? {
        val source = sourceOf(from) ?: return null
        val similar = source.similar(from).ifEmpty { return null }
        val songs = if (from.kind == ItemKind.Song) listOf(source.song(from)) + similar else similar
        val heard = HashSet<String>()
        val fresh = songs.withoutRepeats(heard)
        if (from.kind == ItemKind.Song && fresh.size < 2) return null
        given[fresh.first().key.toString()] = heard
        return fresh.asPart()
    }

    /** What goes on after [song] without it: similar songs, else others of the source, so a queue doesn't just end. */
    suspend fun playOn(song: SourceKey): MixPart? {
        val source = sourceOf(song) ?: return null
        val heard = HashSet<String>()
        listOf(source.song(song)).withoutRepeats(heard)
        given[song.toString()] = heard
        return go(source, song, heard)
    }

    /** The next part of the radio that began with [radio], from its last song [next]. */
    suspend fun more(radio: String, next: SourceKey): MixPart? {
        val source = sourceOf(next) ?: return null
        // Empty after a restart: then a song may come again.
        val heard = given.getOrPut(radio) { HashSet() }
        return go(source, next, heard)
    }

    private suspend fun go(source: MusicSource, from: SourceKey, heard: MutableSet<String>): MixPart? {
        val similar = try {
            source.similar(from)
        } catch (_: SourceException) {
            emptyList() // some songs can't be asked about, the others still can be played
        }
        return (similar.withoutRepeats(heard).ifEmpty { source.others(from).withoutRepeats(heard) }).ifEmpty { null }?.asPart()
    }

    private suspend fun MusicSource.similar(to: SourceKey) =
        mixes?.takeIf { to.kind in it.kinds }?.similar(to, PART).orEmpty().filterNot { it.key == to }

    /** Any songs, those of the same genre first. */
    private suspend fun MusicSource.others(from: SourceKey): List<SourceSong> {
        if (SongOrder.Random !in songOrders) return emptyList()
        val genres = song(from).genres
        return songs(SongOrder.Random, Page(limit = OTHERS)).items.sortedByDescending { it.genres.any(genres::contains) }.take(PART)
    }

    private fun List<SourceSong>.asPart() = MixPart(this, last().key)

    /** In the source's order, without what is in [heard], which these then join. */
    private fun List<SourceSong>.withoutRepeats(heard: MutableSet<String>) = synchronized(heard) {
        filter { song ->
            // The same recording is often there twice, on an album and on a best-of.
            val recording = "${song.title.trim().lowercase()}\n${song.artists.firstOrNull()?.name?.trim()?.lowercase()}"
            val isNew = song.key.toString() !in heard && recording !in heard
            heard += song.key.toString()
            heard += recording
            isNew
        }
    }

    private companion object {
        const val RADIOS = 8
        const val PART = 50
        const val OTHERS = 200
    }
}
