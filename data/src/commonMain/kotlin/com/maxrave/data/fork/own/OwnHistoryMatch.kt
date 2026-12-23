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
package com.maxrave.data.fork.own

import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.searchResult.songs.SongsResult
import kotlin.math.abs

/** Lengths of the same recording differ by the silence around it. */
private const val SLACK_SECONDS = 5

/** `(feat. X)` or `feat. X`, but not what follows it: `[Live]` says that it is another recording. */
private val FEATURING =
    Regex("""\s*[(\[]\s*(?:feat|ft|featuring)\b[^)\]]*[)\]]|\s+(?:feat|ft|featuring)\b\.?\s[^(\[]*""", RegexOption.IGNORE_CASE)
private val BETWEEN_ARTISTS = Regex("""\s*(?:,|;|/|&|\bfeat\b\.?|\bft\b\.?|\bfeaturing\b)\s*""", RegexOption.IGNORE_CASE)

/**
 * The song of YouTube's that surely is [own]: the same title, an artist in common and the same length.
 * A live take or a remix has another title, a cover another artist. Null when none is sure.
 */
internal fun sureMatch(
    own: SongEntity,
    found: List<SongsResult>,
): SongsResult? {
    val title = titleOf(own.title)
    val artists = own.artistName.orEmpty().flatMap(::artistsOf).toSet()
    if (title.isEmpty() || artists.isEmpty() || own.durationSeconds <= 0) return null
    return found.firstOrNull { hit ->
        val seconds = hit.durationSeconds ?: return@firstOrNull false
        titleOf(hit.title.orEmpty()) == title &&
            hit.artists.orEmpty().flatMap { artistsOf(it.name) }.any(artists::contains) &&
            abs(seconds - own.durationSeconds) <= SLACK_SECONDS
    }
}

private fun titleOf(title: String) = plain(title.replace(FEATURING, ""))

private fun artistsOf(line: String) = line.split(BETWEEN_ARTISTS).map(::plain).filter { it.isNotEmpty() }

/** Letters and digits in lower case, words apart. A name of nothing but signs stays as it is. */
private fun plain(text: String): String {
    val words = text.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").split(' ').filter { it.isNotEmpty() }
    return words.joinToString(" ").ifEmpty { text.trim() }
}
