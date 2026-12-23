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
