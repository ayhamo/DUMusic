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
package com.maxrave.data.repository

import com.maxrave.domain.data.model.lyrics.LyricsOffset
import com.maxrave.domain.data.model.lyrics.LyricsOffsetTarget
import com.maxrave.domain.data.player.AudioOutputKind
import com.maxrave.domain.data.player.OutputRef
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class CurrentLyricsOffsetsTest {
    private val speaker = OutputRef("speaker", "Phone", AudioOutputKind.DEVICE_SPEAKER)
    private val buds = OutputRef("bluetooth:Buds", "Buds", AudioOutputKind.BLUETOOTH)

    private val allSongs = MutableStateFlow(0)
    private val playing = MutableStateFlow<String?>("one")
    private val songs = MutableStateFlow(emptyMap<String, Int>())
    private val outputs = MutableStateFlow(emptyMap<String, Int>())
    private val active = MutableStateFlow<OutputRef?>(speaker)
    private var outputsAsked = 0

    private val current =
        CurrentLyricsOffsets(
            allSongs = allSongs,
            playingId = playing,
            songOffset = { id -> songs.map { it[id] ?: 0 } },
            outputOffsets = outputs,
            activeOutput = active.onEach { outputsAsked++ },
        )

    @Test
    fun theThreeAddUp() =
        runBlocking {
            allSongs.value = -100
            songs.value = mapOf("one" to 300)
            outputs.value = mapOf(buds.key to 200)
            assertEquals(200, current.totalMs.first())
            active.value = buds
            assertEquals(400, current.totalMs.first())
            playing.value = "two"
            assertEquals(100, current.totalMs.first())
            playing.value = null
            assertEquals(100, current.totalMs.first())
        }

    @Test
    fun theDeviceIsNotAskedForWhileNoneHasAnOffset() =
        runBlocking {
            songs.value = mapOf("one" to 300)
            assertEquals(300, current.totalMs.first())
            assertEquals(0, outputsAsked)
        }

    @Test
    fun onlyADeviceThatCanLagIsOffered() =
        runBlocking {
            val song = LyricsOffset(LyricsOffsetTarget.Song("one"), 0)
            val all = LyricsOffset(LyricsOffsetTarget.AllSongs, 0)
            assertEquals(listOf(all, song), current.offsets.first())
            active.value = buds
            assertEquals(listOf(all, song, LyricsOffset(LyricsOffsetTarget.Output(buds), 0)), current.offsets.first())
            // The PC names its devices without their kind; its unnamed system default is not one device.
            val pc = OutputRef("{guid}", "WH-1000XM5", AudioOutputKind.OTHER)
            active.value = pc
            assertEquals(LyricsOffsetTarget.Output(pc), current.offsets.first().last().target)
            active.value = pc.copy(name = "")
            assertEquals(listOf(all, song), current.offsets.first())
        }
}
