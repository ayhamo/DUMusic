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
package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.http.Transport
import org.simpmusic.fork.subsonic.http.params
import org.simpmusic.fork.subsonic.lyrics.SongLyrics
import org.simpmusic.fork.subsonic.lyrics.toSongLyrics

class LyricsApi internal constructor(private val transport: Transport) {
    /**
     * Every lyrics track of a song's file, the sung text first. `enhanced` asks for word timing
     * (`songLyrics` 2, Navidrome 0.63); an older server ignores it and sends lines.
     */
    suspend fun lyrics(songId: String): List<SongLyrics> =
        transport.call("getLyricsBySongId", params("id" to songId, "enhanced" to true)) { answer ->
            answer.lyricsList?.structuredLyrics.orEmpty().map { it.toSongLyrics() }.sortedBy { !it.isMain }
        }
}
