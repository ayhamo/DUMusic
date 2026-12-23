/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify

/** A clock that only moves when told to, or when something waits. */
class TestTime(var nowMs: Long = 1_800_000_000_000L) {
    val waits = ArrayList<Long>()
    val time = Time(now = { nowMs }, pause = { waits += it; nowMs += it })
}

class TestScheduler : JobScheduler {
    val planned = HashMap<SpotifyJob, Long>()

    override fun runAt(job: SpotifyJob, timeMs: Long) {
        planned[job] = timeMs
    }

    override fun cancel(job: SpotifyJob) {
        planned -= job
    }
}
