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
