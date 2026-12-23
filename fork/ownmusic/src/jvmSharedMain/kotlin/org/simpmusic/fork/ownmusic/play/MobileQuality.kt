/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic.play

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.simpmusic.fork.ownmusic.kept.Link
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.media.StreamQuality

/** The original, except on mobile data when the user chose less and the server can convert. */
class MobileQuality(private val link: () -> Flow<Link>, private val chosen: Flow<Int?>) {
    suspend fun of(source: MusicSource): StreamQuality {
        val bitRate = chosen.first()
        if (bitRate == null || !source.convertsStreams || !isMetered()) return StreamQuality.Original
        // Not Opus: a player can only jump inside an Ogg stream when it knows the length, which nobody does before the end.
        return StreamQuality.Converted(bitRate, "mp3")
    }

    private suspend fun isMetered() = withTimeoutOrNull(ANSWER_MS) { link().first() } == Link.Metered

    companion object {
        /** In kbit/s. */
        val CHOICES = listOf(320, 192, 128, 96)
        private const val ANSWER_MS = 500L
    }
}
