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

private val STAMP = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>""")

/** Reads enhanced LRC (`<00:10.00>Hello <00:10.50>world <00:11.00>`), or null when [line] has no stamps. */
internal fun readWordStamps(line: String): LyricVoice? {
    val stamps = STAMP.findAll(line).toList()
    if (stamps.isEmpty()) return null
    val text = StringBuilder(line.substring(0, stamps.first().range.first))
    val words = mutableListOf<LyricWord>()
    stamps.forEachIndexed { i, stamp ->
        val next = stamps.getOrNull(i + 1)
        var word = line.substring(stamp.range.last + 1, next?.range?.first ?: line.length)
        // Files put the space before a stamp, after it, or on both sides.
        if (text.isEmpty() || text.last().isWhitespace()) word = word.trimStart()
        val start = text.length
        text.append(word)
        if (word.isNotBlank()) words += LyricWord(stamp.millis(), next?.millis(), word, start until text.length)
    }
    return LyricVoice(role = null, name = null, text = text.toString(), words = words)
}

private fun MatchResult.millis(): Long {
    val (minutes, seconds, fraction) = destructured
    return (minutes.toLong() * 60 + seconds.toLong()) * 1000 + fraction.padEnd(3, '0').toLong()
}
