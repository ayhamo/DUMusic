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
package org.simpmusic.fork.addons

import org.simpmusic.fork.addons.check.FileHead
import org.simpmusic.fork.addons.check.FileInfo
import org.simpmusic.fork.addons.check.HeadRead
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class FileHeadTest {
    private fun info(file: ByteArray): FileInfo = assertIs<HeadRead.Known>(FileHead.read(file.copyOf(minOf(file.size, 65_536)))).info

    @Test
    fun flac() = assertEquals(FileInfo("flac", false, 200.0, 24, 192_000, 2), info(TestFiles.flac(200, 192_000, 24)))

    @Test
    fun mp3() {
        val info = info(TestFiles.id3(500, TestFiles.mp3(200)))
        assertEquals(listOf<Any?>("mp3", 200, 44_100, 320), listOf(info.codec, info.durationSec?.roundToInt(), info.sampleRate, info.kbps))
    }

    @Test
    fun aHeaderFurtherOnIsPointedAt() {
        val file = TestFiles.id3(300_000, TestFiles.flac(200))
        val further = assertIs<HeadRead.Further>(FileHead.read(file.copyOf(65_536)))
        assertEquals("flac", info(file.copyOfRange(further.offset.toInt(), file.size)).codec)

        val last = TestFiles.mp4("mp4a", 200, moovLast = true)
        val moov = assertIs<HeadRead.Further>(FileHead.read(last.copyOf(65_536)))
        assertEquals(FileInfo("aac", false, 200.0, null, 44_100, 2), info(last.copyOfRange(moov.offset.toInt(), last.size)))
    }

    @Test
    fun mp4() {
        assertTrue(info(TestFiles.mp4("mp4a", 200, video = true)).video)
        assertEquals(FileInfo("alac", false, 200.0, 24, 96_000, 2), info(TestFiles.mp4("alac", 200, own = TestFiles.alacBox())))
    }

    @Test
    fun wav() {
        fun le(value: Int, bytes: Int) = ByteArray(bytes) { (value shr (8 * it)).toByte() }
        val file = "RIFF".toByteArray() + le(0, 4) + "WAVEfmt ".toByteArray() + le(16, 4) + le(1, 2) + le(2, 2) + le(44_100, 4) + le(176_400, 4) + le(4, 2) + le(16, 2) +
            "data".toByteArray() + le(176_400 * 10, 4) + ByteArray(100)
        assertEquals(FileInfo("wav", false, 10.0, 16, 44_100, 2), info(file))
    }

    @Test
    fun junkNeverBreaksIt() {
        val random = Random(1)
        val starts = listOf("fLaC", "ID3", "RIFF1234WAVEfmt ", "OggS", "FORM1234AIFFCOMM", "\u0000\u0000\u0000\u0010ftyp", "\u0000\u0000\u0010\u0000moov")
        repeat(3000) { FileHead.read(starts[it % starts.size].toByteArray(Charsets.ISO_8859_1) + random.nextBytes(random.nextInt(200))) }
        FileHead.read(ByteArray(0))
    }
}
