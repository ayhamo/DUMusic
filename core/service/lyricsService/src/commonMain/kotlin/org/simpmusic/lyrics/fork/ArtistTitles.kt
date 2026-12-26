/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class Lookup(
    val results: List<Row> = emptyList(),
) {
    @Serializable
    data class Row(
        val trackName: String? = null,
        val collectionName: String? = null,
    )
}

private val lookupJson = Json { ignoreUnknownKeys = true }

/** Song and album titles in an answer of Apple's public lookup. Its first row is the artist and has neither. */
internal fun readArtistTitles(answer: String): Set<String> =
    lookupJson
        .decodeFromString<Lookup>(answer)
        .results
        .flatMapTo(LinkedHashSet()) { listOfNotNull(it.trackName, it.collectionName) }
