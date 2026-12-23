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
