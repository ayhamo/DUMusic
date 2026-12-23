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
package org.simpmusic.fork.ownmusic

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.Sources
import org.simpmusic.fork.sources.files.replaceWith
import org.simpmusic.fork.sources.model.SourceKey
import java.io.File
import java.io.IOException

/** Hearts on their way to the servers. Only the last wish for a song counts, and it waits in [file] until the server has it. */
internal class OwnHearts(private val sources: Sources, private val file: File) {
    private val lock = Mutex()
    private var kept: Map<SourceKey, Boolean>? = null
    private var wishes = 0

    suspend fun set(song: SourceKey, liked: Boolean) = lock.withLock {
        wishes++
        keep(waiting() + (song to liked))
    }

    /** The user's last wish, else what the server says. Null when it has no hearts or doesn't answer. */
    suspend fun of(song: SourceKey): Boolean? {
        val before = lock.withLock {
            waiting()[song]?.let { return it }
            wishes
        }
        val found = try {
            sources.of(song)?.takeIf { it.favourites != null }?.song(song)?.favourite
        } catch (_: SourceException) {
            null
        }
        // An answer from before a new wish is out of date.
        return lock.withLock { waiting()[song] ?: found.takeIf { wishes == before } }
    }

    /** Sends what waits and gives how many still do. */
    suspend fun flush(): Int {
        val all = lock.withLock { waiting() }
        if (all.isEmpty()) return 0
        val accounts = sources.all().mapTo(HashSet()) { it.account.id }
        val away = HashSet<String>()
        for ((song, liked) in all) {
            if (song.source in away) continue
            val done = song.source !in accounts || send(song, liked) { away += song.source }
            if (done) lock.withLock { if (waiting()[song] == liked) keep(waiting() - song) }
        }
        return lock.withLock { waiting().size }
    }

    /** True when there is nothing more to do for it, which includes a server that will never take it. */
    private suspend fun send(song: SourceKey, liked: Boolean, onAway: () -> Unit): Boolean = try {
        val source = sources.of(song)
        source?.favourites?.set(song, liked)
        if (source == null) onAway() // it waits for a new login
        source != null
    } catch (e: SourceException) {
        if (e.problem == Problem.Unreachable || e.problem == Problem.Login) onAway()
        e.problem == Problem.NotFound || e.problem == Problem.NotSupported || e.problem == Problem.NotAllowed
    }

    private suspend fun waiting(): Map<SourceKey, Boolean> = kept ?: withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext emptyMap()
        file.readLines().mapNotNull { row -> SourceKey.parse(row.drop(1))?.let { it to row.startsWith(LIKED) } }.toMap()
    }.also { kept = it }

    private suspend fun keep(new: Map<SourceKey, Boolean>) {
        kept = new
        withContext(Dispatchers.IO) {
            try {
                file.replaceWith(new.entries.joinToString("\n") { (song, liked) -> (if (liked) LIKED else UNLIKED) + song })
            } catch (_: IOException) {
                // Still known until the app closes, and written with the next change.
            }
        }
    }

    private companion object {
        const val LIKED = "+"
        const val UNLIKED = "-"
    }
}
