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
