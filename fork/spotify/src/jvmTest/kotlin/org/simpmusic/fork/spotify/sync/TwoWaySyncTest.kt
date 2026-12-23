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
package org.simpmusic.fork.spotify.sync

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.spotify.DAY_MS
import org.simpmusic.fork.spotify.HOUR_MS
import org.simpmusic.fork.spotify.MockSpotify.Reply
import org.simpmusic.fork.spotify.SpotifyJob
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TwoWaySyncTest : SyncTestBase() {
    @Test
    fun `off until turned on, and off again when turned off`() {
        spotify.like("alpha")
        assertEquals(SyncProblem.Off, run().problem)
        assertTrue(spotify.server.requests.isEmpty())
        assertTrue(scheduler.planned.isEmpty())

        turnOn(likes = true)
        assertEquals(clock.nowMs, scheduler.planned[SpotifyJob.Sync])
        assertNull(run().problem)
        assertEquals(clock.nowMs + 20 * HOUR_MS, scheduler.planned[SpotifyJob.Sync])

        turnOn(likes = false)
        assertTrue(scheduler.planned.isEmpty())
        assertEquals(SyncProblem.Off, run().problem)
    }

    @Test
    fun `without a connection or a YouTube account nothing runs`() {
        turnOn(likes = true)
        youtube.signedInAs = null
        assertEquals(SyncProblem.NotSignedInToYouTube, run().problem)
        connections.connection = connections.connection!!.copy(ended = true)
        assertEquals(SyncProblem.NotConnected, run().problem)
        connections.connection = null
        assertEquals(SyncProblem.NotConnected, run().problem)
        assertTrue(spotify.server.requests.isEmpty())
    }

    @Test
    fun `what waits for the user is looked at again every day, and at once when they did it`(): Unit = runBlocking {
        turnOn(likes = true)
        youtube.signedInAs = null
        run()
        assertEquals(clock.nowMs + DAY_MS, scheduler.planned[SpotifyJob.Sync])
        val connection = connections.connection!!
        connections.connection = null
        run()
        assertEquals(clock.nowMs + DAY_MS, scheduler.planned[SpotifyJob.Sync])
        connections.connection = connection
        youtube.signedInAs = "channel"
        sync.connected()
        assertEquals(clock.nowMs, scheduler.planned[SpotifyJob.Sync])
        assertNull(run().problem)

        youtube.signedInAs = "other"
        assertEquals(SyncProblem.OtherAccount(Side.YouTube), run().problem)
        assertEquals(clock.nowMs + DAY_MS, scheduler.planned[SpotifyJob.Sync])
        sync.startOver()
        assertEquals(clock.nowMs, scheduler.planned[SpotifyJob.Sync])

        turnOn(likes = false)
        sync.connected()
        sync.startOver()
        assertTrue(scheduler.planned.isEmpty())
    }

    @Test
    fun `another account on either side stops the sync until the user starts over`(): Unit = runBlocking {
        spotify.like("alpha")
        youtube.liked += "v-beta"
        turnOn(likes = true, removals = true)
        run()
        val changes = youtube.changes.size to spotify.changes.size

        youtube.signedInAs = "brand channel"
        youtube.liked.clear()
        youtube.liked += "v-gamma"
        assertEquals(SyncProblem.OtherAccount(Side.YouTube), run().problem)
        connections.connection = connections.connection!!.copy(userId = "partner")
        assertEquals(SyncProblem.OtherAccount(Side.Spotify), run().problem)
        assertEquals(changes, youtube.changes.size to spotify.changes.size)

        // Starting over knows nothing of the past, so it only adds.
        sync.startOver()
        assertNull(run().problem)
        assertEquals(3, spotify.liked.size)
        assertEquals(3, youtube.liked.size)
    }

    @Test
    fun `five failed runs in a row pause it for a day`() {
        turnOn(likes = true)
        spotify.trouble = { Reply(500) }
        repeat(4) { assertIs<SyncProblem.Failed>(run().problem) }
        val paused = assertIs<SyncProblem.Paused>(run().problem)
        assertTrue(paused.untilMs in clock.nowMs + DAY_MS - HOUR_MS..clock.nowMs + DAY_MS)
        assertEquals(paused.untilMs, scheduler.planned[SpotifyJob.Sync])

        spotify.trouble = { null }
        assertIs<SyncProblem.Paused>(run().problem)
        clock.nowMs = paused.untilMs
        assertNull(run().problem)
        assertEquals(0, store.settings.failures)
    }

    @Test
    fun `access taken back asks to connect again`() {
        turnOn(likes = true)
        spotify.trouble = { if (it.path == "/token") Reply(400, """{"error":"invalid_grant"}""") else Reply(401) }
        assertEquals(SyncProblem.NotConnected, run().problem)
        assertTrue(connections.connection!!.ended)
    }

    @Test
    fun `a big library is spread over runs`() {
        val names = (1..70).map { "song$it" }
        names.forEach { spotify.track(it, "Song$it"); youtube.song("v-$it", "Song$it"); spotify.like(it) }
        turnOn(likes = true)
        assertTrue(run().lists.single().unfinished)
        assertEquals(clock.nowMs + HOUR_MS, scheduler.planned[SpotifyJob.Sync])
        assertEquals(60, youtube.liked.size)
        run()
        assertEquals(70, youtube.liked.toSet().size)
        assertQuiet()
    }
}
