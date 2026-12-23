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
package org.simpmusic.fork.subsonic.json

import org.simpmusic.fork.subsonic.model.ReplayGain
import org.simpmusic.fork.subsonic.model.SubsonicResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What servers send that the specification doesn't. */
class ForgivingJsonTest {
    private fun songs(json: String) =
        SubsonicJson.decodeFromString(SubsonicResponse.serializer(), """{"randomSongs":{"song":$json}}""").randomSongs!!.song

    @Test
    fun `a single song without a list around it`() {
        assertEquals(listOf("1"), songs("""{"id":"1","title":"One"}""").map { it.id })
    }

    @Test
    fun `a song without an id is left out, the others stay`() {
        assertEquals(listOf("Two"), songs("""[{"title":"One"},{"id":"2","title":"Two"}]""").map { it.title })
    }

    @Test
    fun `ids as numbers, null lists and null texts`() {
        val song = songs("""[{"id":7,"title":"Seven","artists":null,"album":null,"genre":" "}]""").single()
        assertEquals("7", song.id)
        assertEquals(emptyList(), song.artists)
        assertNull(song.album)
        assertNull(song.genre)
    }

    @Test
    fun `a gain of exactly 0 is a missing tag`() {
        assertEquals(-7.1, ReplayGain(trackGain = 0.0, albumGain = -7.1).gain)
        assertNull(ReplayGain(trackGain = 0.0).gain)
    }
}
