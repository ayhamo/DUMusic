/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
