/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DamagedSongsTest {
    private var now = 1_000L
    private val songs = RecentSongs(lastsMs = 100) { now }

    @Test
    fun aSongIsFetchedAgainOnlyOnceInAWhile() {
        assertTrue(songs.add("a"))
        assertFalse(songs.add("a"))
        assertTrue("another song", songs.add("b"))
        now += 99
        assertTrue("a" in songs)
        assertFalse(songs.add("a"))
        now += 1
        assertFalse("a" in songs)
        assertTrue(songs.add("a"))
    }

    @Test
    fun onlyErrorsOfTheBytesCount() {
        assertTrue(isUnreadable(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED))
        assertTrue(isUnreadable(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertTrue(isUnreadable(PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertFalse(isUnreadable(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED))
        assertFalse(isUnreadable(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED))
        assertFalse(isUnreadable(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertFalse(isUnreadable(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
    }
}
