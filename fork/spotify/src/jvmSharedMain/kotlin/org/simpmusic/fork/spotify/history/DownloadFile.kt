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
package org.simpmusic.fork.spotify.history

import java.io.InputStream
import java.util.Locale

/** A file the user picked: the zip Spotify sent, or a JSON file out of it. [open] is called more than once. */
class DownloadFile(val name: String, val open: () -> InputStream)

/** Which of Spotify's two histories a file belongs to. */
internal enum class HistoryKind {
    /** "Extended streaming history": every play ever, to the second. */
    Extended,

    /** "Account data": the last year, to the minute. */
    Account,
    ;

    companion object {
        /** Null for podcasts, videos and everything else in the download. */
        fun of(fileName: String): HistoryKind? {
            val name = fileName.substringAfterLast('/').lowercase(Locale.ROOT)
            return when {
                !name.endsWith(".json") -> null
                name.startsWith("streaming_history_audio") || name.startsWith("endsong") -> Extended
                name.startsWith("streaminghistory_podcast") || name.startsWith("streaminghistory_audiobook") -> null
                name.startsWith("streaminghistory") -> Account
                else -> null
            }
        }
    }
}
