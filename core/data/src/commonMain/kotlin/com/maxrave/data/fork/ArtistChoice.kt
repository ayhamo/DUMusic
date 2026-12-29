/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.data.repository.matchKey
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

internal data class ArtistCandidate(
    val id: String,
    val name: String?,
)

/**
 * The Apple Music artist who really is [name], or null: no picture is better than someone else's.
 *
 * Several artists can share a name. Then the one whose songs and albums overlap most with [knownTitles], the titles on
 * the artist's YouTube Music page, is taken; without any overlap, or with a tie, none is. [titlesOf] reads the titles
 * of one candidate; what it throws is passed on, because "couldn't look" must not be stored as "has no picture".
 */
internal suspend fun chooseArtist(
    name: String,
    knownTitles: Collection<String>,
    candidates: List<ArtistCandidate>,
    titlesOf: suspend (id: String) -> Collection<String>,
): String? {
    val wanted = name.matchKey()
    if (wanted.isEmpty()) return null
    val sameName = candidates.filter { it.name?.matchKey() == wanted }.distinctBy { it.id }
    if (sameName.size < 2) return sameName.firstOrNull()?.id
    val known = knownTitles.titleKeys()
    if (known.isEmpty()) return null
    val overlaps =
        coroutineScope {
            sameName.take(MOST_COMPARED).map { async { it.id to titlesOf(it.id).titleKeys().count(known::contains) } }.awaitAll()
        }
    val most = overlaps.maxOf { it.second }
    return overlaps.filter { it.second == most }.singleOrNull()?.first?.takeIf { most > 0 }
}

/** "Song (Remastered 2011)", "Song [Live]" and "Album - Single" count as "Song" and "Album". */
private fun Collection<String>.titleKeys(): Set<String> =
    mapNotNullTo(HashSet()) { title ->
        title
            .replace(Extras, "")
            .ifBlank { title }
            .matchKey()
            .ifEmpty { null }
    }

private val Extras = Regex("""\s*[(\[].*$|\s+-\s+.*$""")

/** Every one more costs a request. */
private const val MOST_COMPARED = 5
