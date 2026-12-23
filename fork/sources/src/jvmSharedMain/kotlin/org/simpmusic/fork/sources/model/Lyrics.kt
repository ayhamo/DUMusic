package org.simpmusic.fork.sources.model

/** A song's lyrics. Times are in the song's own time. */
data class Lyrics(
    val lines: List<LyricsLine>,
    /** Whether the lines have times. */
    val synced: Boolean,
    val language: String? = null,
) {
    val wordTimed: Boolean get() = lines.any { it.words.isNotEmpty() }
}

/** [words] is empty without word timing; joined together they give [text]. */
data class LyricsLine(
    val startMs: Long?,
    val text: String,
    val endMs: Long? = null,
    val words: List<LyricsWord> = emptyList(),
)

data class LyricsWord(val startMs: Long, val endMs: Long?, val text: String)
