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

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.simpmusic.fork.spotify.SpotifyJob
import org.simpmusic.fork.spotifyapp.jobs.Alarm
import org.simpmusic.fork.spotifyapp.jobs.Jobs
import org.simpmusic.fork.spotifyapp.store.Notes
import kotlinx.serialization.builtins.serializer
import kotlin.test.Test
import kotlin.test.assertEquals

class JobsTest {
    private class TestAlarm : Alarm {
        val set = ArrayList<Pair<SpotifyJob, Long?>>()

        override fun set(job: SpotifyJob, timeMs: Long) = Unit.also { set += job to timeMs }

        override fun clear(job: SpotifyJob) = Unit.also { set += job to null }
    }

    @Test
    fun `the next run is set when this one is over, also after a failure`(): Unit = runBlocking {
        val alarm = TestAlarm()
        lateinit var jobs: Jobs
        jobs = Jobs(alarm) {
            jobs.runAt(it, 5)
            jobs.runAt(it, 7)
            jobs.runAt(SpotifyJob.PlaceHistory, 9)
            assertEquals(listOf<Pair<SpotifyJob, Long?>>(SpotifyJob.PlaceHistory to 9), alarm.set)
            error("failed")
        }
        jobs.run(SpotifyJob.Sync)
        assertEquals(listOf<Pair<SpotifyJob, Long?>>(SpotifyJob.PlaceHistory to 9, SpotifyJob.Sync to 7), alarm.set)
        jobs.cancel(SpotifyJob.Sync)
        assertEquals(SpotifyJob.Sync to null, alarm.set.last())
    }

    @Test
    fun `what was due while the PC app was closed runs after the next start`() = withDatabase { database, _ ->
        Notes(database).put("x", String.serializer(), "the file exists")
        val closed = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        TimerAlarm(database, closed) { error("too early") }.set(SpotifyJob.Sync, System.currentTimeMillis() + 3_000)
        delay(500)
        closed.cancel()

        val open = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val ran = CompletableDeferred<SpotifyJob>()
        TimerAlarm(database, open) { ran.complete(it) }.start(afterMs = 0)
        assertEquals(SpotifyJob.Sync, withTimeout(10_000) { ran.await() })
        open.cancel()
    }

    @Test
    fun `a new time replaces the old one and a cleared one never comes`() = withDatabase { database, _ ->
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val ran = ArrayList<SpotifyJob>()
        val alarm = TimerAlarm(database, scope) { synchronized(ran) { ran += it } }
        val now = System.currentTimeMillis()
        alarm.set(SpotifyJob.Sync, now + 300)
        alarm.set(SpotifyJob.Sync, now + 400)
        alarm.set(SpotifyJob.PlaceHistory, now + 300)
        alarm.clear(SpotifyJob.PlaceHistory)
        delay(1_200)
        assertEquals(listOf(SpotifyJob.Sync), synchronized(ran) { ran.toList() })
        scope.cancel()
    }
}
