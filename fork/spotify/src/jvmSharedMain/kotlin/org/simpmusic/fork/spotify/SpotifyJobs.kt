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
