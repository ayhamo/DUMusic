/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork.own

import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.library.LibraryCollectionPreview
import com.maxrave.domain.fork.OwnOnDevice
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class KeptInLibraryTest {
    private fun song(
        id: String,
        cover: String?,
    ) = SongEntity(
        videoId = id,
        duration = "",
        durationSeconds = 0,
        isAvailable = true,
        isExplicit = false,
        likeStatus = "",
        thumbnails = cover,
        title = id,
        videoType = "",
        category = null,
        resultType = null,
    )

    private fun device(vararg songs: SongEntity) =
        object : OwnOnDevice {
            override val kept = flowOf(songs.toList())

            override val changes = flowOf(Unit)

            override suspend fun find(id: String) = null

            override suspend fun remove(id: String) = Unit
        }

    @Test
    fun keptSongsCountAsDownloaded() =
        runTest {
            val downloaded = flowOf(LibraryCollectionPreview(2, listOf("a", "b")))
            val shown = downloaded.withKept(device(song("1", "c"), song("2", null), song("3", "d")), covers = 3).first()
            assertEquals(LibraryCollectionPreview(5, listOf("a", "b", "c")), shown)
        }

    @Test
    fun withoutOwnMusicNothingChanges() =
        runTest {
            val downloaded = LibraryCollectionPreview(2, listOf("a"))
            assertEquals(downloaded, flowOf(downloaded).withKept(null, covers = 3).first())
        }
}
