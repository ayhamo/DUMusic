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

import com.maxrave.domain.fork.ClipFraming
import java.io.File
import java.nio.ByteBuffer
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RulesTest {
    @Test
    fun savedLinesKeepTheNewest() {
        val lines = SavedLines(2)
        lines["a"] = "1"
        lines["b"] = "2"
        lines["a"] = "3"
        lines["c"] = "4\tx"
        assertNull(lines["b"])
        val again = SavedLines(2).apply { load(lines.text()) }
        assertEquals("3", again["a"])
        assertEquals("4 x", again["c"])
    }

    @Test
    fun aMissIsAskedAgainAfterADay() {
        val misses = Misses()
        misses.add("song", 1000)
        assertTrue(misses.has("song", 1000 + Misses.KEEP_MS - 1))
        assertTrue(!misses.has("song", 1000 + Misses.KEEP_MS))
        assertTrue(!misses.has("other", 1000))
    }

    @Test
    fun aSongsChoiceReordersTheSources() {
        val order = CanvasSource.DEFAULT_ORDER
        assertEquals(order, SongChoice().order(order))
        assertEquals(listOf(CanvasSource.APPLE, CanvasSource.SPOTIFY), SongChoice().switched(CanvasSource.MUSIC_VIDEO, false).order(order))
        assertEquals(CanvasSource.SPOTIFY, SongChoice(use = CanvasSource.SPOTIFY).order(order).first())
        val picked = SongChoice(off = setOf(CanvasSource.MUSIC_VIDEO), rejected = setOf("v")).withVideo("v")
        assertEquals(CanvasSource.MUSIC_VIDEO, picked.order(CanvasSource.DEFAULT_ORDER.reversed()).first())
        assertEquals(SongChoice(rejected = setOf("v")), picked.without("v"))
        assertTrue(picked.loopKey != picked.withPart("v", 5000).loopKey)
    }

    @Test
    fun anUnreadableChoiceIsTheDefault() {
        assertTrue(SongChoice.parse("rubbish").isDefault)
        assertTrue(SongChoice.parse(null).isDefault)
    }

    @Test
    fun loopFilesAreKeptPerChoiceAndTrimmedOldestFirst() {
        val folder = createTempDirectory().toFile()
        val files = LoopFiles(folder)
        val framing = ClipFraming(0.25f, 0f, 0.1f, 0f, 0.1f)
        files.save("song", SongChoice(), ByteArray(100), "video1", 5000, listOf(30_000, 60_000), framing)
        val other = SongChoice().withVideo("video2")
        files.save("song", other, ByteArray(100), "video2", 7000, emptyList(), framing)

        val loop = assertNotNull(files.load("song", SongChoice()))
        assertEquals(listOf<Any>("video1", 5000L, listOf(30_000L, 60_000L)), listOf(loop.videoId, loop.startMs, loop.others))
        assertEquals(framing, ClipFraming.of(loop.path))
        assertTrue(File(java.net.URI(ClipFraming.withoutFraming(loop.path))).isFile)

        folder.listFiles()!!.filter { it.name == "song..mp4" || it.name == "song.mp4" }.forEach { it.setLastModified(1000) }
        files.trim(150)
        assertNull(files.load("song", SongChoice()))
        assertNotNull(files.load("song", other))
        files.forget("song", "video2")
        assertEquals(0, files.size())
        assertTrue(folder.listFiles()!!.isEmpty())
        folder.delete()
    }

    @Test
    fun theLoopOnScreenIsKept() {
        val folder = createTempDirectory("loops").toFile()
        val files = LoopFiles(folder)
        listOf("shown", "other").forEach { files.save(it, SongChoice(), ByteArray(100), "video", 0, emptyList(), ClipFraming()) }
        files.trim(0, keep = assertNotNull(files.load("shown", SongChoice())).path)
        assertNotNull(files.load("shown", SongChoice()))
        assertNull(files.load("other", SongChoice()))
        files.trim(0)
        assertTrue(folder.listFiles()!!.isEmpty())
        folder.delete()
    }

    @Test
    fun framingFillsTheBoxWithoutTheBars() {
        // A 16:9 clip with an eighth black above and below, in an upright box: the picture is as high as the box.
        val place = ClipFraming(1f, 0f, 0.125f, 0f, 0.125f).place(1600f, 800f, 300f, 600f)
        assertEquals(800f, place.height)
        assertEquals(-100f, place.top)
        assertEquals(1600f, place.width)
        assertEquals(-1300f, place.left)
        val mpv = ClipFraming().mpv(1600f, 900f, 1600f, 900f)
        assertEquals(ClipFraming.Mpv(1f, 0f, 0f), mpv)
    }

    @Test
    fun theStoryboardsLargestSizeIsRead() {
        val board = assertNotNull(Storyboard.parse("https://i.ytimg.com/sb/x/storyboard3_L\$L/\$N.jpg?sqp=1|48#27#100#10#10#0#default#a|160#90#110#5#5#2000#M\$M#s\$x", 220_000))
        assertEquals(5, board.sheets)
        assertEquals("https://i.ytimg.com/sb/x/storyboard3_L1/M4.jpg?sqp=1&sigh=s%24x", board.sheet(4))
        val sheet = GreyPicture(800, 450, IntArray(800 * 450) { 7 })
        assertEquals(10, board.frames(4, sheet).size)
        assertNull(Storyboard.parse("https://live#106#60#0#1#1#5000", 0))
    }

    @Test
    fun theIndexFindsTheFragmentsOfAPart() {
        val box = ByteBuffer.allocate(32 + 3 * 12)
        box.putInt(box.capacity()).put("sidx".toByteArray()).putInt(0).putInt(1).putInt(1000).putInt(0).putInt(0).putShort(0).putShort(3)
        repeat(3) { box.putInt(100 + it).putInt(5000).putInt(0) }
        val index = assertNotNull(DashIndex.parse(box.array(), 0))
        assertEquals(DashIndex.Range(1000, 1099), index.range(1.0, 5.0, 1000))
        assertEquals(DashIndex.Range(1100, 1302), index.range(6.0, 14.0, 1000))
        assertNull(index.range(20.0, 28.0, 1000))
    }
}
