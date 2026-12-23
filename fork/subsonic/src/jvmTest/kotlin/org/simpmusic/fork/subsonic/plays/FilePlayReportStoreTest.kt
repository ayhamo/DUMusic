package org.simpmusic.fork.subsonic.plays

import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class FilePlayReportStoreTest {
    private val folder = Files.createTempDirectory("plays").toFile()
    private val file = folder.resolve("new/plays.json")

    @AfterTest
    fun clean() {
        folder.deleteRecursively()
    }

    @Test
    fun `plays survive a restart`() = runBlocking {
        val plays = listOf(PlayReport("ayla@http://nas", "s1", 1, tried = true), PlayReport("ayla@http://nas", "s2", 2, refusals = 3))
        assertEquals(emptyList(), FilePlayReportStore(file).load())
        FilePlayReportStore(file).save(plays)
        assertEquals(plays, FilePlayReportStore(file).load())
        assertEquals(listOf("plays.json"), file.parentFile.list()?.toList())
    }

    @Test
    fun `a damaged file starts over`() = runBlocking {
        file.parentFile.mkdirs()
        file.writeText("[{\"account\":")
        assertEquals(emptyList(), FilePlayReportStore(file).load())
    }
}
