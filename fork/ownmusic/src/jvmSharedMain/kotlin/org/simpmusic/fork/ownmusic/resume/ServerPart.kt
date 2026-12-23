/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic.resume

import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey

/** The part of a queue that one server can keep. */
internal data class ServerPart(val source: String, val songs: List<SourceKey>, val index: Int, val positionMs: Long) {
    val current: SourceKey get() = songs[index]
}

/**
 * A server knows only its own songs, so YouTube's and those of other sources are left out. When the song that
 * plays is one of those, the place is the beginning of the next one the server has. Null when none comes.
 */
internal fun QueueNow.partFor(servers: Set<String>): ServerPart? {
    if (index !in ids.indices) return null
    val keys = ids.map { id -> SourceKey.parse(id)?.takeIf { it.kind == ItemKind.Song && it.source in servers } }
    val at = (index until keys.size).firstOrNull { keys[it] != null } ?: return null
    val source = keys[at]!!.source
    val from = (at - BEFORE).coerceAtLeast(0)
    val before = keys.subList(from, at).filterNotNull().filter { it.source == source }
    val rest = keys.subList(at, keys.size).filterNotNull().filter { it.source == source }.take(AFTER)
    return ServerPart(source, before + rest, before.size, if (at == index) positionMs.coerceAtLeast(0) else 0)
}

private const val BEFORE = 100
private const val AFTER = 900
