/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
