package org.simpmusic.fork.sources.plays

import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.device.LocalTree
import org.simpmusic.fork.sources.files.FileSource
import org.simpmusic.fork.sources.inTemporaryFolder
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class QueuedPlaysTest {
    private val song = SourceKey("x", ItemKind.Song, "1")

    @Test
    fun `plays wait for the network and aren't counted twice`() = inTemporaryFolder { folder ->
        val source = FileSource(SourceInfo("x", SourceKind.Emby, "x"), LocalTree(emptyList()), File(folder, "i"))
        var failure: SourceException? = SourceException(Problem.Unreachable, "off")
        var last: Long? = null
        val sent = mutableListOf<Long>()
        val target = PlayTarget("x", { _, at -> failure?.let { throw it }; sent += at }, { last })
        fun plays() = QueuedPlays(source, File(folder, "plays"), target)

        plays().run {
            played(song, 10_000)
            played(song, 20_000)
            assertEquals(2, flush())
        }
        // The first did arrive, only its answer was lost.
        failure = null
        last = 10_000
        assertEquals(0, plays().flush())
        assertEquals(listOf(20_000L), sent)
    }

    @Test
    fun `a song that is gone doesn't hold up the others`() = inTemporaryFolder { folder ->
        val source = FileSource(SourceInfo("x", SourceKind.Emby, "x"), LocalTree(emptyList()), File(folder, "i"))
        val target = PlayTarget("x", { _, _ -> throw SourceException(Problem.NotFound, "gone") }, { null })
        val plays = QueuedPlays(source, File(folder, "plays"), target)
        plays.played(song, 1)
        assertEquals(0, plays.flush())
    }
}
