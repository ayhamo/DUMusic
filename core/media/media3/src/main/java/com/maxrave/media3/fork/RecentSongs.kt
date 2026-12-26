/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork

/** Songs something was done for a short while ago, so it is not done again at once. */
internal class RecentSongs(
    private val lastsMs: Long,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val since = HashMap<String, Long>()

    /** False when [videoId] is still in here. */
    @Synchronized
    fun add(videoId: String): Boolean {
        val now = nowMs()
        since.values.removeAll { now - it >= lastsMs }
        return since.putIfAbsent(videoId, now) == null
    }

    @Synchronized
    operator fun contains(videoId: String): Boolean = since[videoId]?.let { nowMs() - it < lastsMs } == true
}
