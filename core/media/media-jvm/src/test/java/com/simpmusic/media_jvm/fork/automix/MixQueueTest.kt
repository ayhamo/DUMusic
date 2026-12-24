/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class MixQueueTest {
    private class Song(val id: String)

    private val songs = listOf("a", "b", "c").map(::Song)

    private fun List<Song>.place(item: Song, index: Int) = placeOf(item, index) { x, y -> x.id == y.id }

    @Test
    fun theNextSongIsFoundAgainAfterAnEdit() {
        val (a, b, c) = songs
        assertEquals(1, songs.place(b, 1))
        assertEquals("another one was put before it", 2, listOf(a, Song("x"), b, c).place(b, 1))
        assertEquals("shuffled", 0, listOf(b, c, a).place(b, 1))
        assertEquals("its entry was renewed", 1, listOf(a, Song("b"), c).place(b, 1))
        assertEquals("removed", -1, listOf(a, c).place(b, 1))
        assertEquals("the same song twice: the entry itself", 2, listOf(a, Song("b"), b).place(b, 1))
    }

    @Test
    fun aLinkThatFailsIsNoLink() {
        assertEquals("link", runBlocking { orNull { "link" } })
        assertNull(runBlocking { orNull<String> { throw IOException("offline") } })
        assertThrows(CancellationException::class.java) { runBlocking { orNull<String> { throw CancellationException("the user skipped") } } }
    }

    @Test
    fun aFileThatIsNotOpenHasNoLength() {
        assertEquals("a copy that starts 2 s later", 0L, songLengthMs(0.0, -2.0))
        assertEquals(182_000L, songLengthMs(180.0, -2.0))
        assertEquals(179_500L, songLengthMs(180.0, 0.5))
    }
}
