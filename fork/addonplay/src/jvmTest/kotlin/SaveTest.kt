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
package org.simpmusic.fork.addonplay

import com.maxrave.domain.data.model.metadata.Line
import com.maxrave.domain.fork.addons.SongToSave
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.simpmusic.fork.addonplay.save.FileTags
import org.simpmusic.fork.addonplay.save.FlacFile
import org.simpmusic.fork.addonplay.save.FlacFromMp4
import org.simpmusic.fork.addonplay.save.Mp4
import org.simpmusic.fork.addonplay.save.Mp4Tagger
import org.simpmusic.fork.addonplay.save.SongSaver
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SaveTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val cover = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
    private val song = SongToSave(
        "v1", "Títle", listOf("A", "B"), "Album", 200.0, null,
        listOf(Line("0", "61500", words = "<01:01.50> one <01:02.00> two"), Line("0", "65000", words = "three")), "",
    )
    private val tags = FileTags.of(song, cover)
    private val sound = ByteArray(5000) { (it * 7).toByte() }

    private fun file(name: String, vararg parts: ByteArray) = File(folder.root, name).apply { writeBytes(parts.fold(ByteArray(0)) { a, b -> a + b }) }

    private fun int(n: Int): ByteArray = ByteBuffer.allocate(4).putInt(n).array()

    private fun info(samples: Long): ByteArray =
        ByteBuffer.allocate(34).putShort(4096).putShort(4096).put(ByteArray(6)).putLong((44_100L shl 44) or (1L shl 41) or (15L shl 36) or samples).array()

    private fun comment(vararg fields: String): ByteArray {
        fun le(n: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array()
        return (listOf("maker") + fields).foldIndexed(ByteArray(0)) { i, all, s -> all + le(s.toByteArray().size) + s.toByteArray() + if (i == 0) le(fields.size) else ByteArray(0) }
    }

    /** The blocks of a FLAC file, and what comes after them. */
    private fun read(file: File): Pair<List<Pair<Int, ByteArray>>, ByteArray> {
        val data = ByteBuffer.wrap(file.readBytes())
        assertEquals("fLaC", String(ByteArray(4).also { data.get(it) }))
        val blocks = ArrayList<Pair<Int, ByteArray>>()
        do {
            val head = data.getInt()
            blocks += (head ushr 24 and 0x7F) to ByteArray(head and 0xFFFFFF).also { data.get(it) }
        } while (head >= 0)
        return blocks to ByteArray(data.remaining()).also { data.get(it) }
    }

    private fun fields(comment: ByteArray): List<String> {
        val data = ByteBuffer.wrap(comment).order(ByteOrder.LITTLE_ENDIAN)
        fun text() = String(ByteArray(data.getInt()).also { data.get(it) })
        assertEquals("maker", text())
        return List(data.getInt()) { text() }
    }

    @Test
    fun `lyrics become a sheet, with word times in a field of their own`() {
        assertEquals("[01:01.50]one two\n[01:05.00]three", tags.lyrics)
        assertEquals("[01:01.50]<01:01.50> one <01:02.00> two\n[01:05.00]three", tags.wordLyrics)
        assertEquals("one", FileTags.of(song.copy(lyrics = listOf(Line("0", "0", words = "one"))), null).lyrics)
        assertNull(FileTags.of(song.copy(lyrics = listOf(Line("0", "0", words = " "))), null).lyrics)
        assertNull(FileTags.of(song.copy(lyrics = null), null).lyrics)
    }

    @Test
    fun `a long name is cut to what every disk takes, between whole characters`() {
        fun name(title: String) = SongSaver.nameOf(song.copy(title = title, artists = emptyList()))
        assertEquals("a_b", name(" a/b. "))
        assertEquals("a".repeat(150), name("a".repeat(400)))
        assertEquals("\u591C".repeat(80), name("\u591C".repeat(200)))
        assertEquals("a" + "\uD83C\uDFB5".repeat(59), name("a" + "\uD83C\uDFB5".repeat(100)))
        assertEquals("v1", name("..."))
    }

    @Test
    fun `a FLAC gets our tags, and keeps its own others and its sound`() {
        val old = comment("title=Old", "TRACKNUMBER=7")
        val from = file("in", "fLaC".toByteArray(), int(34), info(9), int((1 shl 24) or 10), ByteArray(10), int((0x84 shl 24) or old.size), old, sound)
        val to = File(folder.root, "out")
        FlacFile.tag(from, to, tags)
        val (blocks, rest) = read(to)
        assertEquals(listOf(0, 4, 6), blocks.map { it.first })
        assertContentEquals(info(9), blocks[0].second)
        assertEquals(
            listOf("TITLE=Títle", "ARTIST=A", "ARTIST=B", "ALBUM=Album", "LYRICS=${tags.lyrics}", "WORD_LYRICS=${tags.wordLyrics}", "TRACKNUMBER=7"),
            fields(blocks[1].second),
        )
        assertContentEquals(cover, blocks[2].second.takeLast(cover.size).toByteArray())
        assertContentEquals(sound, rest)
        assertFailsWith<IOException> { FlacFile.tag(file("no", ByteArray(100)), to, tags) }
    }

    @Test
    fun `FLAC comes out of a fragmented MP4 whole, with its length`() {
        val dfLa = Mp4.box("dfLa", ByteArray(4), int((0x80 shl 24) or 34), info(0))
        val stsd = Mp4.box("stsd", ByteArray(4), int(1), Mp4.box("fLaC", ByteArray(28), dfLa))
        val trak = Mp4.box("trak", Mp4.box("mdia", Mp4.box("minf", Mp4.box("stbl", stsd))))
        val trex = Mp4.box("trex", ByteArray(4), int(1), int(1), int(4096), int(0), int(0))
        val head = arrayOf(Mp4.box("ftyp", "iso5".toByteArray(), int(0)), Mp4.box("moov", trak, Mp4.box("mvex", trex)))
        fun fragment(from: Int, sizes: List<Int>): Array<ByteArray> {
            fun moof(offset: Int) = Mp4.box(
                "moof",
                Mp4.box("traf", Mp4.box("tfhd", int(0x20000), int(1)), Mp4.box("trun", int(0x201), int(sizes.size), int(offset), *sizes.map(::int).toTypedArray())),
            )
            return arrayOf(moof(moof(0).size + 8), Mp4.box("mdat", sound.copyOfRange(from, from + sizes.sum())))
        }
        val from = file("dash", *head, *fragment(0, listOf(1000, 1500)), Mp4.box("styp", ByteArray(8)), *fragment(2500, listOf(2500)))
        assertTrue(FlacFromMp4.isOne(from))
        val to = File(folder.root, "out.flac")
        FlacFromMp4.take(from, to)
        val (blocks, rest) = read(to)
        assertContentEquals(info(3 * 4096), blocks.single().second)
        assertContentEquals(sound, rest)
        assertFalse(FlacFromMp4.isOne(to))
    }

    @Test
    fun `an MP4 gets our tags and still finds its sound`() {
        fun moov(place: Int) = Mp4.box(
            "moov",
            Mp4.box("trak", Mp4.box("mdia", Mp4.box("minf", Mp4.box("stbl", Mp4.box("stco", ByteArray(4), int(1), int(place)))))),
            Mp4.box("udta", Mp4.box("meta", ByteArray(4), Mp4.box("ilst", Mp4.box("trkn", ByteArray(3)), Mp4.box("\u00A9nam", ByteArray(5))))),
        )
        val start = Mp4.box("ftyp", ByteArray(8))
        val from = file("in", start, moov(start.size + moov(0).size + 8), Mp4.box("mdat", sound))
        val to = File(folder.root, "out")
        Mp4Tagger.tag(from, to, tags)
        val data = to.readBytes()
        val stco = Mp4.find(data, "moov", "trak", "mdia", "minf", "stbl", "stco")!!
        val place = ByteBuffer.wrap(data).getInt(stco.body.toInt() + 8)
        assertContentEquals(sound, data.copyOfRange(place, place + sound.size))
        val meta = Mp4.find(data, "moov", "udta", "meta")!!
        val list = Mp4.find(data, "ilst", from = meta.body.toInt() + 4, until = meta.end.toInt())!!
        assertEquals(listOf("\u00A9nam", "\u00A9ART", "\u00A9alb", "\u00A9lyr", "covr", "trkn"), Mp4.boxes(data, list.body.toInt(), list.end.toInt()).map { it.type })
        assertEquals("Títle", String(data, list.body.toInt() + 24, "Títle".toByteArray().size))
    }
}
