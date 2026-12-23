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
