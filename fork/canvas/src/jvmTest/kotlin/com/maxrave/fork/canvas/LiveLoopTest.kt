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
package com.maxrave.fork.canvas

import kotlinx.coroutines.runBlocking
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertNotNull

/** Asks the real YouTube, so it only runs with -PliveCanvas. The loops are left in the folder named by LOOP_OUT. */
class LiveLoopTest {
    private object Reader : PictureReader {
        override fun picture(bytes: ByteArray): GreyPicture? {
            val image = ImageIO.read(bytes.inputStream()) ?: return null
            return GreyPicture(image.width, image.height, IntArray(image.width * image.height) { brightness(image.getRGB(it % image.width, it / image.width)) })
        }

        override fun frames(file: File): List<IntArray> = emptyList()
    }

    @Test
    fun realSongsGetALoop() {
        if (System.getProperty("liveCanvas") != "true") return
        val loops = desktopVideoLoops(File(System.getenv("LOOP_OUT") ?: "/out/loops"), Reader)
        val songs =
            listOf(
                LoopSong("4NRXx6U8ABQ", "Blinding Lights", "The Weeknd", 200_000),
                LoopSong("rYEDA3JcQqw", "Rolling in the Deep", "Adele", 228_000),
                LoopSong("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", 213_000),
            )
        runBlocking {
            for (song in songs) {
                val loop = loops.find(song, SongChoice())
                println("LOOP ${song.title}: $loop, most replayed ${loop?.let { loops.mostReplayedMs(it.videoId, song.durationMs) }}")
                assertNotNull(loop, song.title)
            }
            println("VIDEOS " + loops.videos(songs[0], emptySet()).take(3))
        }
    }
}
