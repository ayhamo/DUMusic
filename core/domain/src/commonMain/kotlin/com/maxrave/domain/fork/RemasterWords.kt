/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

private val REMASTER = setOf("remaster", "remastered")
private val YEAR = Regex("(19|20)\\d\\d")

/**
 * A title's words without "Remastered 2011" or "2011 Remaster": a remaster is the same recording, and in a short
 * title these words outweigh the rest. The first word always stays, and so does a year that isn't the remaster's.
 */
internal fun List<String>.withoutRemaster(): List<String> {
    val drop = mutableSetOf<Int>()
    forEachIndexed { at, word ->
        if (at == 0 || word !in REMASTER) return@forEachIndexed
        drop += at
        listOf(at + 1, at - 1).firstOrNull { it > 0 && getOrNull(it)?.matches(YEAR) == true }?.let { drop += it }
    }
    return filterIndexed { at, _ -> at !in drop }
}
