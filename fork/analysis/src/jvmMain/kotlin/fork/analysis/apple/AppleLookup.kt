/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis.apple

import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import org.simpmusic.fork.addons.Song

/** [AppleMusic] for the song queue: never holds a song up for long, and never fails louder than a line in the log. */
class AppleLookup(client: OkHttpClient) {
    private val apple = AppleMusic(client.newBuilder().callTimeout(LONGEST_SEC, TimeUnit.SECONDS).build())

    fun find(song: Song, log: (String) -> Unit): AppleSong? =
        try {
            apple.find(song).also { if (it == null) log("${song.id}: not on Apple Music") }
        } catch (e: IOException) {
            log("${song.id}: Apple Music can't be asked: ${e.message}")
            null
        } catch (e: RuntimeException) {
            log("${song.id}: Apple Music's answer isn't understood: $e")
            null
        }

    private companion object {
        /** For each of the at most six requests, one more when the token has run out. */
        const val LONGEST_SEC = 5L
    }
}
