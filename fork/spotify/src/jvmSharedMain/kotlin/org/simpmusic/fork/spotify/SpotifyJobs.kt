/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify

/** Work that runs in the background. Each job is one `run()` call. */
enum class SpotifyJob {
    /** `TwoWaySync.run()`. Wants an unmetered network. */
    Sync,

    /** `HistoryPlacer.run()` */
    PlaceHistory,
}

/** Runs jobs later: WorkManager on Android, a timer on the PC. */
interface JobScheduler {
    /** Replaces an earlier time for the same job. A time that has passed means now. */
    fun runAt(job: SpotifyJob, timeMs: Long)

    fun cancel(job: SpotifyJob)
}
