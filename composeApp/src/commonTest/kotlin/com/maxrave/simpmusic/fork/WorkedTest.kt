/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import com.maxrave.domain.utils.LocalResource
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorkedTest {
    private val loading = LocalResource.Loading<String>()
    private val success = LocalResource.Success("done")

    @Test
    fun onlyAChangeThatEndsWellWorked() =
        runBlocking {
            assertTrue(flowOf(loading, success, success).worked())
            assertFalse(flowOf(loading, success, LocalResource.Error<String>("YouTube refused")).worked())
            assertFalse(flowOf<LocalResource<String>>(loading).worked(), "the playlist is gone")
        }
}
