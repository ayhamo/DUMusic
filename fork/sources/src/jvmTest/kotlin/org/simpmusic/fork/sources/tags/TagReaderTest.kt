/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.tags

import org.simpmusic.fork.sources.audio
import org.simpmusic.fork.sources.media.MemoryReader
import org.simpmusic.fork.sources.media.RangeReader
import java.io.ByteArrayOutputStream
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The files are ffmpeg's; it says each lasts 1 second (up to 1.05 with the encoder's padding). */
class TagReaderTest {
    private val withPicture = listOf("full.flac", "v23.mp3", "v24.mp3", "end.m4a", "front.m4a")
    private val withLyrics = listOf("full.flac", "v23.mp3", "end.m4a", "front.m4a", "vorbis.ogg", "opus.opus")
    private val all = withPicture + listOf("vorbis.ogg", "opus.opus", "opus.webm", "info.wav", "tagged.aiff", "plain.aac", "bare.mp3")

    private fun read(bytes: ByteArray) = TagReader.read(MemoryReader(bytes))

    @Test
    fun `every format gives the same tags`() {
        for (name in all - "bare.mp3") {
            val tags = read(audio(name)).tags()
            assertEquals("Größe – 大", tags.title, name)
            assertEquals(listOf("AC/DC"), tags.artists, name)
            assertEquals("Test Album", tags.album, name)
            assertEquals(3, tags.track, name)
            assertEquals(2014, tags.year, name)
            assertEquals(listOf("Rock"), tags.genres, name)
            if (name != "info.wav") { // its tags have no place for these
                assertEquals("Various Artists", tags.albumArtist, name)
                assertEquals(2, tags.disc, name)
            }
        }
    }

    @Test
    fun `every format gives its length`() {
        for (name in all - "plain.aac") {
            val length = assertNotNull(read(audio(name)).tags().durationMs, name)
            assertTrue(length in 990..1060, "$name: $length")
        }
    }

    @Test
    fun `covers and lyrics are found`() {
        for (name in withPicture) assertTrue(isImage(assertNotNull(read(audio(name)).picture(), name)), name)
        for (name in withLyrics) assertEquals("[00:00.10]la la", read(audio(name)).lyrics(), name)
    }

    @Test
    fun `word times from any app come before plain lyrics`() {
        assertEquals("[00:01.00]words", TagCollector().apply { add("LYRICS", "plain"); add("SOMEAPP_LYRICS", "[00:01.00]words") }.lyrics())
    }

    @Test
    fun `quality and loudness`() {
        val flac = read(audio("full.flac")).tags()
        assertEquals(44_100, flac.sampleRate)
        assertEquals(16, flac.bitDepth)
        assertEquals(-6.5, flac.replayGainDb)
        assertEquals(-6.5, read(audio("v23.mp3")).tags().replayGainDb)
        assertEquals(8_000, read(audio("tagged.aiff")).tags().sampleRate)
    }

    @Test
    fun `a file cut off anywhere gives what it has`() {
        for (name in all) {
            val bytes = audio(name)
            for (size in 0 until minOf(bytes.size, 3_000)) read(bytes.copyOf(size)).run { tags(); picture(); lyrics() }
        }
    }

    @Test
    fun `damaged files neither crash nor hang`() {
        val random = Random(1)
        for (name in all) {
            val bytes = audio(name)
            repeat(1_500) {
                val broken = bytes.copyOf()
                repeat(4) { broken[random.nextInt(minOf(broken.size, 1_500))] = random.nextInt().toByte() }
                read(broken).run { tags(); picture(); lyrics() }
            }
        }
    }

    @Test
    fun `a lost connection isn't taken for a damaged file`() {
        val mp3 = audio("v23.mp3")
        val failing = object : RangeReader by MemoryReader(mp3) {
            override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int = throw java.io.IOException("lost")
        }
        assertFailsWith<java.io.IOException> { TagReader.read(failing) }
    }

    @Test
    fun `the audio itself isn't loaded`() {
        val flac = audio("full.flac") + ByteArray(5_000_000)
        var loaded = 0
        val counting = object : RangeReader by MemoryReader(flac) {
            override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int =
                MemoryReader(flac).read(position, buffer, offset, count).also { loaded += it }
        }
        TagReader.read(counting).tags()
        assertTrue(loaded <= 128 * 1024, "$loaded")
    }

    @Test
    fun `the first tags there ever were`() {
        val v1 = ByteArray(128).also { tag ->
            "TAGOld Song".encodeToByteArray().copyInto(tag)
            "Someone".encodeToByteArray().copyInto(tag, 33)
        }
        assertEquals("Old Song", read(audio("bare.mp3") + v1).tags().title)
    }

    @Test
    fun `ID3 2_2 and a tag with extra zeros`() {
        fun v22(id: String, text: String) = id.encodeToByteArray() + byteArrayOf(0, 0, (text.length + 1).toByte(), 0) + text.encodeToByteArray()
        assertEquals("Hi", read(id3(2, 0, v22("TT2", "Hi"))).tags().title)

        // UTF-16 begins with FF FE; this writer put a 0 after every FF.
        val frame = "TIT2".encodeToByteArray() + byteArrayOf(0, 0, 0, 5, 0, 0, 1, -1, 0, -2, 65, 0)
        assertEquals("A", read(id3(3, 0x80, frame)).tags().title)
    }

    @Test
    fun `sizes as old iTunes wrote them`() {
        val lyrics = "x".repeat(200)
        val frame = "USLT".encodeToByteArray() + byteArrayOf(0, 0, 0, 205.toByte(), 0, 0, 0, 101, 110, 103, 0) + lyrics.encodeToByteArray()
        val title = "TIT2".encodeToByteArray() + byteArrayOf(0, 0, 0, 3, 0, 0, 3, 72, 105)
        val found = read(id3(4, 0, frame + title))
        assertEquals(lyrics, found.lyrics())
        assertEquals("Hi", found.tags().title)
    }

    @Test
    fun `an Ogg cover and several artists`() {
        val picture = byteArrayOf(0, 0, 0, 3, 0, 0, 0, 0, 0, 0, 0, 0) + ByteArray(16) + byteArrayOf(0, 0, 0, 4, -119, 80, 78, 71)
        val comments = listOf(
            "METADATA_BLOCK_PICTURE=" + java.util.Base64.getEncoder().encodeToString(picture),
            "artist=One", "ARTIST=Two", "genre=Pop; Soul", "DATE=1999",
        )
        val out = ByteArrayOutputStream()
        fun number(value: Int) = repeat(4) { out.write(value shr (8 * it)) }
        number(0)
        number(comments.size)
        comments.forEach { number(it.length); out.write(it.encodeToByteArray()) }
        val found = TagCollector().also { readVorbisComments(Window(out.toByteArray()), it) }
        assertEquals(listOf("One", "Two"), found.tags().artists)
        assertEquals(listOf("Pop", "Soul"), found.tags().genres)
        assertEquals(4, found.picture()?.size)
    }

    @Test
    fun `something else has no tags`() {
        assertEquals(AudioTags(), read("just a text file, long enough".encodeToByteArray()).tags())
        assertNull(read(ByteArray(0)).picture())
    }

    private fun id3(version: Int, flags: Int, frames: ByteArray): ByteArray {
        val size = frames.size + 10
        return "ID3".encodeToByteArray() + byteArrayOf(version.toByte(), 0, flags.toByte(), 0, 0, (size shr 7).toByte(), (size and 0x7f).toByte()) +
            frames + ByteArray(10)
    }

    @Test
    fun `other formats aren't given an MP3's length`() {
        val random = Random(2)
        repeat(20) { assertEquals(AudioTags(), read(random.nextBytes(100_000).also { "DSD ".encodeToByteArray().copyInto(it) }).tags()) }
    }

    @Test
    fun `sizes too large to add up are only damage`() {
        fun box(type: String, size: Long) = byteArrayOf(0, 0, 0, 1) + type.encodeToByteArray() + ByteArray(8) { (size shr (56 - 8 * it)).toByte() }
        val start = byteArrayOf(0, 0, 0, 16) + "ftypM4A ".encodeToByteArray() + ByteArray(4)
        val file = start + box("moov", Long.MAX_VALUE) + box("free", Long.MAX_VALUE - 24) + ByteArray(64)
        assertEquals(AudioTags(), read(file).tags())
    }
}
