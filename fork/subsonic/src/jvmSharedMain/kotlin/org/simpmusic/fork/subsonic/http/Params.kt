/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.http

internal typealias Param = Pair<String, String>

/** Request parameters: null leaves one out, a list repeats it once per item. */
internal fun params(vararg values: Pair<String, Any?>): List<Param> = values.flatMap { (name, value) ->
    when (value) {
        null -> emptyList()
        is Iterable<*> -> value.map { name to it.toString() }
        else -> listOf(name to value.toString())
    }
}
