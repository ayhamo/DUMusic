/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import com.maxrave.domain.fork.ForkLoudness
import com.maxrave.domain.fork.OwnLoudness
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong

/** Reads the loudness that file tags and servers give as ReplayGain. */
internal class OwnSongLoudness(
    /** What is known of a song that is kept on this device: its server may be out of reach. */
    private val kept: (SourceKey) -> SourceSong?,
    private val sourceOf: suspend (SourceKey) -> MusicSource?,
) : OwnLoudness {
    /** What servers said, so that a song starts at its level when it was asked about before. */
    private val told = object : LinkedHashMap<SourceKey, Float?>() {
        override fun removeEldestEntry(eldest: Map.Entry<SourceKey, Float?>) = size > MAX_TOLD
    }

    override suspend fun loudnessDb(id: String): Float? {
        val key = SourceKey.parse(id)?.takeIf { it.kind == ItemKind.Song } ?: return null
        kept(key)?.let { return levelOf(it) }
        synchronized(told) { if (key in told) return told[key] }
        val song = try {
            sourceOf(key)?.song(key)
        } catch (_: SourceException) {
            null
        } ?: return null
        return levelOf(song).also { synchronized(told) { told[key] = it } }
    }

    private fun levelOf(song: SourceSong) = song.replayGainDb?.let(ForkLoudness::ofReplayGain)

    private companion object {
        const val MAX_TOLD = 500
    }
}
