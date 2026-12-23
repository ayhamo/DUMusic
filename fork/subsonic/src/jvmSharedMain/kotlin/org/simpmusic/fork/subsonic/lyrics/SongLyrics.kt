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
package org.simpmusic.fork.subsonic.lyrics

/** One lyrics track of a song. All times are in the song's own time, the file's offset already applied. */
data class SongLyrics(
    /** `main` is the sung text; others are translations and pronunciations. */
    val kind: String,
    /** As tagged, often an ISO 639 code; null when the file doesn't say. */
    val language: String?,
    /** Whether the lines have times. */
    val synced: Boolean,
    val lines: List<LyricLine>,
) {
    val isMain: Boolean get() = kind == MAIN
    val isWordTimed: Boolean get() = lines.any { it.voices.isNotEmpty() }

    internal companion object {
        const val MAIN = "main"
    }
}

data class LyricLine(
    val startMs: Long?,
    /** Only when the file says so. */
    val endMs: Long?,
    val text: String,
    /** Who sings what in this line, word by word. Empty without word timing; more than one for duets and backing vocals. */
    val voices: List<LyricVoice> = emptyList(),
)

data class LyricVoice(
    /** The singer's part and name, when the file has them. */
    val role: String?,
    val name: String?,
    val text: String,
    val words: List<LyricWord>,
)

/** A word or syllable. [range] is its place in [LyricVoice.text], null when the server's own doesn't fit the text. */
data class LyricWord(val startMs: Long, val endMs: Long?, val text: String, val range: IntRange?)
