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
