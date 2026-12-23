/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay.save

import com.maxrave.domain.data.model.metadata.Line
import com.maxrave.domain.fork.addons.SongToSave
import java.util.Locale

/** What is written into a saved file. */
internal class FileTags(
    val title: String,
    val artists: List<String>,
    val album: String?,
    /** An LRC sheet, or plain text for lyrics without times. */
    val lyrics: String?,
    /** The sheet with word times, in a field that our app reads. */
    val wordLyrics: String?,
    /** JPEG or PNG. */
    val cover: ByteArray?,
) {
    companion object {
        /** Far over any real sheet, so that a broken answer doesn't blow up the file. */
        private const val MOST_CHARS = 64_000
        private val WORD_TIME = Regex("<\\d+:\\d+(\\.\\d+)?>")
        private val SPACES = Regex("\\s+")

        fun of(song: SongToSave, cover: ByteArray?): FileTags {
            val lines = song.lyrics.orEmpty()
            val hasWords = lines.any { WORD_TIME.containsMatchIn(it.words) }
            return FileTags(
                title = song.title,
                artists = song.artists,
                album = song.album?.ifBlank { null },
                lyrics = sheet(lines) { it.words.replace(WORD_TIME, " ").replace(SPACES, " ").trim() },
                wordLyrics = if (hasWords) sheet(lines) { it.words.trim() } else null,
                cover = cover,
            )
        }

        private fun sheet(lines: List<Line>, text: (Line) -> String): String? {
            if (lines.all { text(it).isBlank() }) return null
            val timed = lines.any { (it.startTimeMs.toLongOrNull() ?: 0) > 0 }
            return lines.joinToString("\n") { line -> if (timed) stamp(line.startTimeMs.toLongOrNull() ?: 0) + text(line) else text(line) }
                .takeIf { it.length <= MOST_CHARS }
        }

        private fun stamp(ms: Long) = "[%02d:%02d.%02d]".format(Locale.ROOT, ms / 60_000, ms / 1000 % 60, ms % 1000 / 10)
    }
}

internal fun ByteArray.isPng() = size > 8 && this[0] == 0x89.toByte() && this[1] == 'P'.code.toByte()

internal fun ByteArray.isJpeg() = size > 3 && this[0] == 0xFF.toByte() && this[1] == 0xD8.toByte()
