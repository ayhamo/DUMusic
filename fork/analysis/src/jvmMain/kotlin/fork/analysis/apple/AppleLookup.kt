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
        /** For each of the at most four requests. */
        const val LONGEST_SEC = 5L
    }
}
