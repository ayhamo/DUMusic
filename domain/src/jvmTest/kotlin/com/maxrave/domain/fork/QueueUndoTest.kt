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

import com.maxrave.domain.data.model.browse.album.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QueueUndoTest {
    @Test
    fun `one change is told from its before and after`() {
        assertEquals(QueueChange.Added(1, 2), between("abc", "axybc"))
        assertEquals(QueueChange.Removed(1, listOf("b", "c")), between("abcd", "ad"))
        assertEquals(QueueChange.Moved(0, 2), between("abcd", "bcad"))
        assertEquals(QueueChange.Moved(3, 1), between("abcd", "adbc"))
        assertNull(between("abc", "abc"))
        assertNull(between("abcd", "dcba"))
    }

    @Test
    fun `a radio dropping and adding songs is not another change`() {
        assertEquals(0, dropped("abc", "abcde"))
        assertEquals(2, dropped("abcd", "cdef"))
        assertNull(dropped("abcd", "abdc"))
        assertNull(dropped("abc", "xyz"))
    }

    @Test
    fun `a removed song returns to its place`() = undoes("abcde") { it.remove(3) }

    @Test
    fun `a removed first song returns to its place`() = undoes("abcde", playing = 2) { it.remove(0) }

    @Test
    fun `an added song leaves`() = undoes("abcde") { it.insertNext(song('x')) }

    @Test
    fun `a moved song goes back`() = undoes("abcde") { it.move(4, 1) }

    @Test
    fun `a drag over several rows is one change`() =
        run("abcdef") { queue, undo ->
            for (row in 5 downTo 2) {
                undo.change { queue.move(row, row - 1) }
                delay(5)
            }
            settle()
            assertEquals("afbcde", queue.text())
            undo.undo()
            settle()
            assertEquals("abcdef", queue.text())
            assertEquals(false, undo.available.first())
        }

    @Test
    fun `a slow drag is one change too`() =
        run("abcdef") { queue, undo ->
            for (row in 5 downTo 3) undo.change { queue.move(row, row - 1) }.join().also { settle() }
            undo.undo()
            settle()
            assertEquals("abcdef", queue.text())
        }

    @Test
    fun `changes are taken back one by one, last first`() =
        run("abcde") { queue, undo ->
            undo.change { queue.remove(4) }
            settle()
            undo.change { queue.remove(1) }
            settle()
            undo.undo()
            settle()
            assertEquals("abcd", queue.text())
            undo.undo()
            settle()
            assertEquals("abcde", queue.text())
        }

    @Test
    fun `it still works after a radio moved on`() =
        run("abcde") { queue, undo ->
            undo.change { queue.remove(3) }
            settle()
            queue.set("bcefg")
            undo.undo()
            settle()
            assertEquals("bcdefg", queue.text())
        }

    @Test
    fun `another queue cannot be undone`() =
        run("abcde") { queue, undo ->
            undo.change { queue.remove(3) }
            settle()
            assertEquals(true, undo.available.first())
            queue.set("vwxyz")
            assertEquals(false, undo.available.first())
            undo.undo()
            settle()
            assertEquals("vwxyz", queue.text())
        }

    private fun undoes(
        songs: String,
        playing: Int = 0,
        edit: suspend (FakeQueue) -> Unit,
    ) = run(songs, playing) { queue, undo ->
        undo.change { edit(queue) }
        settle()
        assertEquals(true, undo.available.first())
        undo.undo()
        settle()
        assertEquals(songs, queue.text())
    }

    private fun run(
        songs: String,
        playing: Int = 0,
        test: suspend CoroutineScope.(FakeQueue, QueueUndo) -> Unit,
    ) = runBlocking {
        val queue = FakeQueue(songs, playing)
        test(queue, QueueUndo(queue, this, settleMs = 40))
    }

    private suspend fun settle() = delay(250)

    private fun between(
        before: String,
        after: String,
    ) = QueueChange.between(before.map(Char::toString), after.map(Char::toString)) { it }

    private fun dropped(
        then: String,
        now: String,
    ) = QueueChange.droppedSince(then.map(Char::toString), now.map(Char::toString))
}

private class FakeQueue(
    songs: String,
    private val playing: Int,
) : EditableQueue {
    override val tracks = MutableStateFlow(songs.map(::song))

    fun set(songs: String) {
        tracks.value = songs.map(::song)
    }

    fun text() = tracks.value.joinToString("") { it.videoId }

    override fun playingAt() = playing

    override fun playerSize() = tracks.value.size

    override suspend fun insertNext(song: Track) = edit { it.add(playing + 1, song) }

    override fun remove(at: Int) = edit { it.removeAt(at) }

    override suspend fun move(
        from: Int,
        to: Int,
    ) = edit { it.add(to, it.removeAt(from)) }

    private fun edit(change: (MutableList<Track>) -> Unit) {
        tracks.value = tracks.value.toMutableList().also(change)
    }
}

private fun song(id: Char) =
    Track(
        album = null,
        artists = null,
        duration = null,
        durationSeconds = null,
        isAvailable = true,
        isExplicit = false,
        likeStatus = null,
        thumbnails = null,
        title = "Song $id",
        videoId = id.toString(),
        videoType = null,
        category = null,
        feedbackTokens = null,
        resultType = null,
    )
