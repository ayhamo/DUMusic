/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.repository.SongRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MixFilesTest {
    private val library = Library()
    private val files = MixFiles(noSongs()).also { MixLibrary.instance = library }

    @AfterTest
    fun away() {
        MixLibrary.instance = null
    }

    @Test
    fun `only a file that changes saved mixes asks`() =
        runBlocking {
            assertEquals(MixFiles.State.SAVED, files.import { "new" }?.state)
            assertEquals(listOf(false), library.saved)
            val asks = files.import { "changes" }!!
            assertEquals(MixFiles.State.ASKS, asks.state)
            assertEquals(MixFiles.State.REFUSED, files.import { "refused" }?.state)
            assertNull(files.import { "broken" })
            assertNull(files.import { error("no such file") })
            assertEquals(listOf(false), library.saved)
            assertEquals(MixFiles.State.SAVED, files.save(asks.file, replace = true).state)
            assertEquals(listOf(false, true), library.saved)
        }

    @Test
    fun `a full disk is told from having no mixes`() =
        runBlocking {
            assertEquals(false, files.export { })
            library.text = "{}"
            var written = ""
            assertEquals(true, files.export { written = it })
            assertEquals("{}", written)
            assertNull(files.export { error("disk full") })
        }

    @Test
    fun `a song the app doesn't know plays by its id`() =
        runBlocking {
            val tracks = files.tracks(files.import { "new" }!!.file)
            assertEquals(listOf("a" to "First", "b" to "b"), tracks.map { it.videoId to it.title })
        }

    private class Library : MixLibrary {
        val saved = mutableListOf<Boolean>()
        var text: String? = null

        override fun read(text: String): MixImport {
            check(text != "broken")
            return MixImport(
                refused = "Not a mix file".takeIf { text == "refused" },
                new = 1,
                same = 0,
                changes = if (text == "changes") listOf("a to b: longer") else emptyList(),
                notes = emptyList(),
                songs = listOf(MixSong("a", "First", "Someone"), MixSong("b", null, null)),
                name = null,
                file = null,
            )
        }

        override fun save(file: MixImport, replace: Boolean) {
            saved += replace
        }

        override suspend fun export(pair: SongPair?, names: suspend (videoId: String) -> Pair<String, String>?) = text
    }

    private fun noSongs() =
        Proxy.newProxyInstance(SongRepository::class.java.classLoader, arrayOf(SongRepository::class.java)) { _, _, _ -> flowOf(null) } as SongRepository
}
