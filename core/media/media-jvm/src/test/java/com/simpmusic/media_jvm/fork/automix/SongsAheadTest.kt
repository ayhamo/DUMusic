/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.data.player.GenericMediaMetadata
import fork.analysis.PcmFile
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongsAheadTest {
    private val folder = Files.createTempDirectory("ahead").toFile()
    private val decodes = ArrayList<String>()
    private val files = HashMap<String, File>()
    private val broken = HashSet<String>()

    private fun items(vararg ids: String) = ids.map { GenericMediaItem(it, null, GenericMediaMetadata.EMPTY) }

    private fun onServiceThread(test: suspend (SongsAhead) -> Unit) {
        val thread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + thread)
        val songs =
            SongsAhead(scope, { item, file ->
                decodes += item.mediaId
                if (item.mediaId in broken) {
                    null
                } else {
                    file.writeBytes(ByteArray(80))
                    files[item.mediaId] = file
                    PcmFile(file, 44_100, floats = true)
                }
            }, folder)
        try {
            runBlocking { withContext(thread) { withTimeout(10_000) { test(songs) } } }
        } finally {
            scope.cancel()
            thread.close()
            folder.deleteRecursively()
        }
    }

    private suspend fun SongsAhead.read(id: String): Long? = this.with(id) { it.frames }

    /** A song is let go of in its own time. */
    private suspend fun leaves(vararg ids: String) {
        while (folder.listFiles().orEmpty().toSet() != ids.map { files[it] }.toSet()) delay(10)
    }

    @Test
    fun aSongIsDecodedOnceForBothItsMixes() =
        onServiceThread { songs ->
            songs.keepForMix(items("a", "b"))
            assertEquals(10L, songs.read("a"))
            assertEquals(10L, songs.read("b"))
            songs.keepForMixOnly(listOf("b"))
            leaves("b")
            assertNull(songs.read("a"))
            songs.keepForMix(items("b", "c"))
            assertEquals(10L, songs.read("b"))
            assertEquals(10L, songs.read("c"))
            assertEquals(listOf("a", "b", "c"), decodes)
            songs.keepForMix(emptyList())
            leaves()
        }

    @Test
    fun theOverviewAndTheMixLetGoOfTheirOwnSongsOnly() =
        onServiceThread { songs ->
            songs.keepForMix(items("a", "b"))
            songs.keep(items("b", "c"))
            for (id in listOf("a", "b", "c")) assertEquals(10L, songs.read(id))
            songs.keep(emptyList())
            leaves("a", "b")
            songs.keep(items("a", "b"))
            songs.keepForMix(emptyList())
            assertEquals(10L, songs.read("a"))
            assertEquals(10L, songs.read("b"))
            assertEquals(3, decodes.size)
            songs.keep(emptyList())
            leaves()
        }

    @Test
    fun aSongThatFailedIsTriedAgainForTheNextMix() =
        onServiceThread { songs ->
            broken += "a"
            songs.keepForMix(items("a"))
            assertNull(songs.read("a"))
            broken -= "a"
            songs.keepForMix(items("a"))
            assertEquals(10L, songs.read("a"))
        }
}
