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
package org.simpmusic.fork.addonplay.save

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The file is not built the way it should be; the disk is fine. */
internal class BrokenFile(message: String) : IOException(message)

/** Writes tags into FLAC files: a new head, then the sound as it was. */
internal object FlacFile {
    private const val STREAMINFO = 0
    private const val PADDING = 1
    private const val COMMENT = 4
    private const val PICTURE = 6
    private const val MOST_BLOCK = 0xFFFFFF
    private const val FRONT_COVER = 3

    class Block(val type: Int, val data: ByteArray)

    /** @throws IOException when [from] is no FLAC file. */
    fun tag(from: File, to: File, tags: FileTags) {
        RandomAccessFile(from, "r").use { file ->
            val blocks = readHead(file)
            to.outputStream().buffered(1 shl 16).use { out ->
                writeHead(out, tagged(blocks, tags))
                copyRest(file, out)
            }
        }
    }

    /** Leaves [file] at the first sound. Some files have an ID3 tag in front, which FLAC doesn't know: it is dropped. */
    private fun readHead(file: RandomAccessFile): List<Block> {
        val start = ByteArray(10).also { if (file.length() >= 10) file.readFully(it) }
        val id3 = if (String(start, 0, 3, Charsets.ISO_8859_1) == "ID3") 10 + (6..9).fold(0) { sum, i -> (sum shl 7) or (start[i].toInt() and 0x7F) } else 0
        file.seek(id3.toLong())
        val magic = ByteArray(4)
        if (file.length() < id3 + 42) throw BrokenFile("not a FLAC file")
        file.readFully(magic)
        if (String(magic, Charsets.ISO_8859_1) != "fLaC") throw BrokenFile("not a FLAC file")
        val blocks = ArrayList<Block>()
        do {
            val head = file.readInt()
            val size = head and MOST_BLOCK
            if (file.filePointer + size > file.length()) throw BrokenFile("a broken FLAC file")
            blocks += Block((head ushr 24) and 0x7F, ByteArray(size).also(file::readFully))
        } while (head >= 0)
        if (blocks.first().type != STREAMINFO) throw BrokenFile("a broken FLAC file")
        return blocks
    }

    private fun tagged(blocks: List<Block>, tags: FileTags): List<Block> {
        val old = blocks.firstOrNull { it.type == COMMENT }?.let { runCatching { readComments(it.data) }.getOrNull() }
        val kept = blocks.filter { it.type != COMMENT && it.type != PADDING && (it.type != PICTURE || tags.cover == null) }
        return kept + Block(COMMENT, comments(old, tags)) + listOfNotNull(tags.cover?.let(::picture)).filter { it.data.size <= MOST_BLOCK }
    }

    fun writeHead(out: java.io.OutputStream, blocks: List<Block>) {
        val data = DataOutputStream(out)
        data.writeBytes("fLaC")
        blocks.forEachIndexed { i, block ->
            data.writeInt(((if (i == blocks.lastIndex) 0x80 else 0) or block.type shl 24) or block.data.size)
            data.write(block.data)
        }
        data.flush()
    }

    private class Comments(val vendor: String, val fields: List<Pair<String, String>>)

    private fun readComments(data: ByteArray): Comments {
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        fun text() = String(ByteArray(buffer.getInt()).also { buffer.get(it) }, Charsets.UTF_8)
        val vendor = text()
        return Comments(vendor, List(buffer.getInt()) { text().let { it.substringBefore('=').uppercase() to it.substringAfter('=', "") } })
    }

    /** What the file already said, such as its track number, stays unless we know better. */
    private fun comments(old: Comments?, tags: FileTags): ByteArray {
        val ours = buildList {
            add("TITLE" to tags.title)
            tags.artists.forEach { add("ARTIST" to it) }
            tags.album?.let { add("ALBUM" to it) }
            tags.lyrics?.let { add("LYRICS" to it) }
            tags.wordLyrics?.let { add("WORD_LYRICS" to it) }
        }
        val names = ours.map { it.first }.toSet() + (if (tags.cover != null) setOf("METADATA_BLOCK_PICTURE") else emptySet())
        val all = ours + old?.fields.orEmpty().filter { it.first !in names }
        val out = ByteArrayOutputStream()
        fun number(n: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array())
        fun text(s: String) = s.toByteArray().let {
            number(it.size)
            out.write(it)
        }
        text(old?.vendor.orEmpty())
        number(all.size)
        all.forEach { (name, value) -> text("$name=$value") }
        return out.toByteArray()
    }

    private fun picture(image: ByteArray): Block {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply {
            val mime = if (image.isPng()) "image/png" else "image/jpeg"
            writeInt(FRONT_COVER)
            writeInt(mime.length)
            writeBytes(mime)
            writeInt(0) // no description
            repeat(4) { writeInt(0) } // width, height, depth and colours: not said
            writeInt(image.size)
            write(image)
        }
        return Block(PICTURE, out.toByteArray())
    }
}

internal fun copyRest(from: RandomAccessFile, to: java.io.OutputStream, until: Long = from.length()) {
    val buffer = ByteArray(1 shl 16)
    while (from.filePointer < until) {
        val read = from.read(buffer, 0, minOf(buffer.size.toLong(), until - from.filePointer).toInt())
        if (read < 0) throw BrokenFile("the file ended early")
        to.write(buffer, 0, read)
    }
}
