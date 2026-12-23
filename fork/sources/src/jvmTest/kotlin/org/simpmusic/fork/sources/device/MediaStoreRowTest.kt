/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.device

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaStoreRowTest {
    private val row = MediaStoreRow(
        id = 12, path = "/storage/emulated/0/Music/X/a.flac", title = "Song", artist = "Someone", album = "X",
        track = 2005, year = 0, durationMs = 200_000, sizeBytes = 5, bitRate = 320_000, modifiedSeconds = 9,
    )

    @Test
    fun `a row as a song`() {
        val song = row.toSong("device")
        assertEquals("/storage/emulated/0/Music/X/a.flac", song.key.item)
        assertEquals(2 to 5, song.disc to song.track)
        assertNull(song.year)
        assertEquals(320, song.file.bitRate)
        assertEquals(9_000, song.addedAtMs)
    }

    @Test
    fun `the id may change, the key not`() {
        assertEquals(row.toSong("device").key, row.copy(id = 99).toSong("device").key)
    }

    @Test
    fun `what Android doesn't know isn't shown`() {
        val song = row.copy(path = "/m/02. Who - What.mp3", title = "02. Who - What", artist = "<unknown>", album = "", track = null).toSong("device")
        assertEquals("What", song.title)
        assertEquals("Who", song.artists.single().name)
        assertEquals(2, song.track)
        assertNull(song.albumKey)
    }

    @Test
    fun `short sounds are left out, unknown lengths not`() {
        assertFalse(row.copy(durationMs = 4_000).isLongEnough)
        assertTrue(row.copy(durationMs = 0).isLongEnough && row.copy(durationMs = null).isLongEnough && row.isLongEnough)
    }
}
