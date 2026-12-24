/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.common.fork.holdsOwnKey
import com.maxrave.common.fork.isOwnSong
import com.maxrave.common.fork.youTubeIdOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OwnSongFailuresTest {
    private var now = 0L
    private val failures = OwnSongFailureMemory { now }

    @Test
    fun theSourcesReasonIsToldOnce() {
        failures.noAnswer(SONG, "Couldn't connect")
        assertEquals(OwnSongFailure.NoAnswer("Couldn't connect"), failures.toTell("Video$SONG"))
        assertNull(failures.toTell(SONG))
        now = 5_000
        assertEquals(OwnSongFailure.Undecodable, failures.toTell(SONG))
    }

    @Test
    fun aSongThatAnsweredAfterAllIsNotBlamedOnTheServer() {
        failures.noAnswer(SONG, "Couldn't connect")
        failures.answered(SONG)
        assertEquals(OwnSongFailure.Undecodable, failures.toTell(SONG))
    }

    @Test
    fun ownSongsAreToldFromVideos() {
        assertTrue(isOwnSong(SONG))
        assertTrue(isOwnSong("Video$SONG"))
        assertFalse(isOwnSong("dQw4w9WgXcQ"))
        assertFalse(isOwnSong(null))
        assertNull(youTubeIdOrNull(SONG))
    }

    @Test
    fun ownKeysAreFoundInAddresses() {
        assertTrue(holdsOwnKey("https://i.ytimg.com/vi/$SONG/maxresdefault.jpg"))
        assertTrue(holdsOwnKey("https://a.b/?v=own%3Asong%3Anavidrome-1%3A7"))
        assertTrue(holdsOwnKey("""{"playlistId":"RDAMVM$SONG"}"""))
        assertFalse(holdsOwnKey("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=own"))
    }

    private companion object {
        const val SONG = "own:song:navidrome-0a1b2c:tr-7"
    }
}
