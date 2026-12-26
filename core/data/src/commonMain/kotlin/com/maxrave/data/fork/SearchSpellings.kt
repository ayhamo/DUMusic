/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

/**
 * The spellings of [query] to ask SQLite for, whose LIKE ignores case only for A to Z: as typed, small, large, and with a
 * large letter at the start or at every word.
 */
internal fun searchSpellings(query: String): Set<String> {
    if (query.all { it.code < 128 }) return setOf(query)
    val small = query.lowercase()
    return setOf(
        query,
        small,
        query.uppercase(),
        small.replaceFirstChar(Char::titlecase),
        small.split(' ').joinToString(" ") { it.replaceFirstChar(Char::titlecase) },
    )
}
