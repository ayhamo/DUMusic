/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.domain.data.model.lyrics.LyricsOffset
import com.maxrave.domain.data.model.lyrics.LyricsOffsetTarget
import com.maxrave.domain.data.player.AudioOutputKind
import com.maxrave.domain.data.player.OutputRef
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

class OffsetsNowTest {
    private val headphones = OutputRef("wasapi/{1}", "Headphones", AudioOutputKind.BLUETOOTH)
    private val allSongs = LyricsOffset(LyricsOffsetTarget.AllSongs, 100)
    private val ofHeadphones = LyricsOffset(LyricsOffsetTarget.Output(headphones), 200)

    private fun offsets(output: Flow<OutputRef?>): Flow<List<LyricsOffset>> =
        output.map { if (it == null) listOf(allSongs) else listOf(allSongs, ofHeadphones) }

    @Test
    fun everyAnswerHasTheOutputThePlayerHasToLookUp() =
        runBlocking {
            val output = MutableStateFlow<OutputRef?>(null)
            // As the PC's player does it: looked up while somebody asks, forgotten after.
            val player =
                launch {
                    output.subscriptionCount.map { it > 0 }.distinctUntilChanged().collectLatest { wanted ->
                        if (wanted) {
                            delay(50)
                            output.value = headphones
                        } else {
                            output.value = null
                        }
                    }
                }
            repeat(2) {
                assertEquals(listOf(allSongs, ofHeadphones), offsetsNow(offsets(output), output))
                withTimeout(5_000) { while (output.value != null) delay(5) }
            }
            player.cancel()
        }

    @Test
    fun withoutAnOutputTheOthersAreAnswered() =
        runBlocking {
            val none = MutableStateFlow<OutputRef?>(null)
            assertEquals(listOf(allSongs), withTimeout(5_000) { offsetsNow(offsets(none), none) })
        }
}
