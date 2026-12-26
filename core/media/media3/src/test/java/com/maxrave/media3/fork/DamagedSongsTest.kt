/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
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

    @Test
    fun onlyABrokenFileMayReplaceADownload() {
        assertTrue(mayReplaceDownload(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED))
        assertTrue(mayReplaceDownload(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertFalse(mayReplaceDownload(PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertFalse(mayReplaceDownload(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
    }

    @Test
    fun aDecoderErrorConcernsOnlyTheHalfThatFailed() {
        val decoding = PlaybackException.ERROR_CODE_DECODING_FAILED
        assertEquals(listOf("Videoa"), damagedKeys("a", decoding, picture = true))
        assertEquals(listOf("a"), damagedKeys("a", decoding, picture = false))
        assertEquals(listOf("a", "Videoa"), damagedKeys("a", PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED, picture = false))
        assertEquals(emptyList<String>(), damagedKeys("a", PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, picture = false))
    }

    @After
    fun startOver() {
        AroundDownloads.downloadedAnew("a")
        AroundDownloads.skips("a", 0)
    }

    @Test
    fun aDamagedDownloadIsPlayedAroundUntilTheNewOneStartsAFreshPlay() {
        assertFalse(AroundDownloads.skips("a", 0))
        AroundDownloads.add("a")
        assertTrue(AroundDownloads.skips("a", 0))
        assertTrue(AroundDownloads.skips("Videoa", 500))
        AroundDownloads.downloadedAnew("a")
        assertTrue("still the play that began around it", AroundDownloads.skips("a", 500))
        assertFalse(AroundDownloads.skips("a", 0))
        assertFalse(AroundDownloads.skips("Videoa", 500))
    }
}
