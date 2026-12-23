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
package org.simpmusic.fork.subsonic.plays

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.subsonic.SubsonicServerTest
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerPlayReportsTest : SubsonicServerTest() {
    private val target by lazy { client.playReports("ayla") }

    private fun play(startedAt: String) = PlayReport(target.account, "s1", Instant.parse(startedAt).toEpochMilli())

    @Test
    fun `a play is sent with the time it started`() = runBlocking {
        server.answer("ok")
        target.report(play("2026-12-01T20:15:30.123Z"))
        assertEquals(listOf("id" to "s1", "time" to "1796156130123", "submission" to "true"), server.requests.single().ownParams())
    }

    @Test
    fun `the song's latest play tells whether a play arrived`() = runBlocking {
        // The song was last played at 20:15:30.123.
        repeat(3) { server.answer("song") }
        assertTrue(target.hasCounted(play("2026-12-01T20:15:30.123Z")))
        assertTrue(target.hasCounted(play("2026-12-01T20:15:30.900Z")), "a server may drop the milliseconds")
        assertFalse(target.hasCounted(play("2026-12-01T21:00:00Z")))
    }

    @Test
    fun `the account's name holds no secret`() {
        assertEquals("ayla@${server.url}", target.account)
    }
}
