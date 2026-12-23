/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import org.simpmusic.fork.spotify.SpotifyJob
import org.simpmusic.fork.spotifyapp.jobs.Alarm
import org.simpmusic.fork.spotifyapp.store.Notes
import org.simpmusic.fork.spotifyapp.store.SpotifyDatabase

/** Timers while the app is open. The times are kept, so what was due while it was closed runs after the next start. */
class TimerAlarm(
    private val database: SpotifyDatabase,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    private val run: suspend (SpotifyJob) -> Unit,
) : Alarm {
    private val notes = Notes(database)
    private val saving = Mutex()
    private val times = HashMap<SpotifyJob, Long>()
    private val timers = HashMap<SpotifyJob, Job>()

    /** Call once at the start of the app. Waits [afterMs], so that the start itself stays quick. */
    fun start(afterMs: Long = 60_000) {
        scope.launch {
            if (!database.exists) return@launch
            val saved = notes.get(NOTE, Saved).orEmpty()
            synchronized(times) {
                SpotifyJob.entries.forEach { job ->
                    saved[job.name]?.takeIf { job !in times }?.let { set(job, maxOf(it, now() + afterMs)) }
                }
            }
        }
    }

    override fun set(job: SpotifyJob, timeMs: Long) = change(job, timeMs)

    override fun clear(job: SpotifyJob) = change(job, null)

    private fun change(job: SpotifyJob, timeMs: Long?) = synchronized(times) {
        timers.remove(job)?.cancel()
        if (timeMs == null) {
            times -= job
        } else {
            times[job] = timeMs
            timers[job] = scope.launch {
                delay(timeMs - now())
                synchronized(times) { timers -= job }
                run(job)
                // Unless the run set the next time, this one is done with.
                synchronized(times) { if (times[job] == timeMs && job !in timers) times -= job }
                save()
            }
        }
        scope.launch { save() }
        Unit
    }

    private suspend fun save() = saving.withLock {
        val current = synchronized(times) { times.mapKeys { it.key.name } }
        notes.put(NOTE, Saved, current)
    }

    private companion object {
        const val NOTE = "alarms"
        val Saved = MapSerializer(String.serializer(), Long.serializer())
    }
}
