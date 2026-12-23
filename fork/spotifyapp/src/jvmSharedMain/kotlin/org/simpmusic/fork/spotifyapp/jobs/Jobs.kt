/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.jobs

import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.simpmusic.fork.spotify.JobScheduler
import org.simpmusic.fork.spotify.SpotifyJob

/** Wakes the app for a job: WorkManager on Android, a timer on the PC. */
interface Alarm {
    /** Replaces the job's earlier time. A time that has passed means now. */
    fun set(job: SpotifyJob, timeMs: Long)

    fun clear(job: SpotifyJob)
}

/**
 * Runs the jobs an [Alarm] wakes the app for. A job plans its own next run before it ends, and setting an alarm stops
 * the job it is for, so that time is passed on only when the run is over.
 */
class Jobs(private val alarm: Alarm, private val work: suspend (SpotifyJob) -> Unit) : JobScheduler {
    private val running = HashSet<SpotifyJob>()
    private val next = HashMap<SpotifyJob, Long>()

    override fun runAt(job: SpotifyJob, timeMs: Long): Unit = synchronized(this) {
        if (job in running) next[job] = timeMs else alarm.set(job, timeMs)
    }

    override fun cancel(job: SpotifyJob): Unit = synchronized(this) {
        next -= job
        if (job !in running) alarm.clear(job)
    }

    suspend fun run(job: SpotifyJob) {
        if (!synchronized(this) { running.add(job) }) return
        try {
            work(job)
        } catch (_: CancellationException) {
            // Either this run is stopped, or only its work was, by an undo.
            currentCoroutineContext().ensureActive()
        } catch (e: Exception) {
            // Jobs plan their own next try. The message may name songs or accounts.
            Logger.w("SpotifyJobs", "$job stopped: ${e.javaClass.simpleName}")
        } finally {
            synchronized(this) {
                running -= job
                next.remove(job)?.let { alarm.set(job, it) }
            }
        }
    }
}
