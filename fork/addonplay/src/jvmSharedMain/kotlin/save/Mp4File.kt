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

/** The boxes an MP4 file is made of. */
internal object Mp4 {
    class Box(val type: String, val start: Long, val body: Long, val end: Long)

    fun boxes(file: RandomAccessFile): List<Box> {
        val all = ArrayList<Box>()
        var at = 0L
        while (at + 8 <= file.length()) {
            file.seek(at)
            val short = file.readInt().toLong() and 0xFFFFFFFFL
            val type = ByteArray(4).also(file::readFully).let { String(it, Charsets.ISO_8859_1) }
            val body = if (short == 1L) at + 16 else at + 8
            val size = when (short) {
                0L -> file.length() - at
                1L -> file.readLong()
                else -> short
            }
            if (size < body - at || at + size > file.length()) throw IOException("a broken MP4 file")
            all += Box(type, at, body, at + size)
            at += size
        }
        return all
    }

    /** The boxes inside [data], from [from] on. */
    fun boxes(data: ByteArray, from: Int = 0, until: Int = data.size): List<Box> {
        val all = ArrayList<Box>()
        val buffer = ByteBuffer.wrap(data)
        var at = from
        while (at + 8 <= until) {
            val size = buffer.getInt(at)
            if (size < 8 || size > until - at) break
            all += Box(String(data, at + 4, 4, Charsets.ISO_8859_1), at.toLong(), at + 8L, at.toLong() + size)
            at += size
        }
        return all
    }

    /** The first box along [path] inside [data]. */
    fun find(data: ByteArray, vararg path: String, from: Int = 0, until: Int = data.size): Box? {
        val box = boxes(data, from, until).firstOrNull { it.type == path.first() } ?: return null
        return if (path.size == 1) box else find(data, *path.copyOfRange(1, path.size), from = box.body.toInt(), until = box.end.toInt())
    }

    fun box(type: String, vararg parts: ByteArray): ByteArray {
        val size = 8 + parts.sumOf { it.size }
        val out = ByteArrayOutputStream(size)
        DataOutputStream(out).apply {
            writeInt(size)
            writeBytesLatin(type)
            parts.forEach(::write)
        }
        return out.toByteArray()
    }

    /** The © of iTunes' names is one byte. */
    private fun DataOutputStream.writeBytesLatin(text: String) = write(text.toByteArray(Charsets.ISO_8859_1))

    fun read(file: RandomAccessFile, box: Box, limit: Int = 64 * 1024 * 1024): ByteArray {
        if (box.end - box.start > limit) throw IOException("a broken MP4 file")
        file.seek(box.start)
        return ByteArray((box.end - box.start).toInt()).also(file::readFully)
    }
}

/** Writes tags into MP4 files the way iTunes does, in one piece or in fragments. */
internal object Mp4Tagger {
    private const val TEXT = 1
    private const val JPEG = 13
    private const val PNG = 14
    private val PARENTS = setOf("trak", "mdia", "minf", "stbl")

    /** @throws IOException when [from] is no MP4 file. */
    fun tag(from: File, to: File, tags: FileTags) {
        RandomAccessFile(from, "r").use { file ->
            val boxes = Mp4.boxes(file)
            val place = boxes.firstOrNull { it.type == "moov" } ?: throw IOException("not an MP4 file")
            val old = Mp4.read(file, place)
            val sized = moov(old, tags, 0)
            // The sound after it moves by as much as it grows, and is found by its place in the file.
            val new = moov(old, tags, sized.size - old.size, after = place.end)
            to.outputStream().buffered(1 shl 16).use { out ->
                for (box in boxes) {
                    when (box.type) {
                        "moov" -> out.write(new)
                        // An index of fragments by their old places. Players do without it.
                        "mfra" -> Unit
                        else -> {
                            file.seek(box.start)
                            copyRest(file, out, box.end)
                        }
                    }
                }
            }
        }
    }

    private fun moov(old: ByteArray, tags: FileTags, moved: Int, after: Long = 0): ByteArray {
        val inside = Mp4.boxes(old, 8)
        val kept = inside.filter { it.type != "udta" }.map { shifted(old, it, moved, after) }
        val udta = inside.firstOrNull { it.type == "udta" }
        val others = udta?.let { u -> Mp4.boxes(old, u.body.toInt(), u.end.toInt()).filter { it.type != "meta" }.map { old.part(it) } }.orEmpty()
        return Mp4.box("moov", *kept.toTypedArray(), Mp4.box("udta", *others.toTypedArray(), meta(old, udta, tags)))
    }

    private fun ByteArray.part(box: Mp4.Box) = copyOfRange(box.start.toInt(), box.end.toInt())

    private fun shifted(data: ByteArray, box: Mp4.Box, by: Int, after: Long): ByteArray = when (box.type) {
        in PARENTS -> Mp4.box(box.type, *Mp4.boxes(data, box.body.toInt(), box.end.toInt()).map { shifted(data, it, by, after) }.toTypedArray())
        "stco", "co64" -> data.part(box).also { part ->
            val places = ByteBuffer.wrap(part)
            val wide = box.type == "co64"
            repeat(places.getInt(12)) { i ->
                if (wide) {
                    val at = 16 + i * 8
                    if (places.getLong(at) >= after) places.putLong(at, places.getLong(at) + by)
                } else {
                    val at = 16 + i * 4
                    val place = places.getInt(at).toLong() and 0xFFFFFFFFL
                    if (place >= after) places.putInt(at, (place + by).toInt())
                }
            }
        }
        else -> data.part(box)
    }

    private fun meta(old: ByteArray, udta: Mp4.Box?, tags: FileTags): ByteArray {
        val ours = buildList {
            add(text("\u00A9nam", tags.title))
            add(text("\u00A9ART", tags.artists.joinToString(", ")))
            tags.album?.let { add(text("\u00A9alb", it)) }
            tags.lyrics?.let { add(text("\u00A9lyr", it)) }
            tags.cover?.let { add(item("covr", if (it.isPng()) PNG else JPEG, it)) }
        }
        val names = ours.map { String(it, 4, 4, Charsets.ISO_8859_1) }.toSet()
        val before = udta?.let { Mp4.find(old, "meta", from = it.body.toInt(), until = it.end.toInt()) }
            // It begins with four bytes of version and flags.
            ?.let { Mp4.find(old, "ilst", from = it.body.toInt() + 4, until = it.end.toInt()) }
            ?.let { Mp4.boxes(old, it.body.toInt(), it.end.toInt()) }.orEmpty()
        val kept = before.filter { it.type !in names }.map { old.part(it) }
        val handler = Mp4.box("hdlr", ByteArray(8), "mdirappl".toByteArray(), ByteArray(9))
        return Mp4.box("meta", ByteArray(4), handler, Mp4.box("ilst", *ours.toTypedArray(), *kept.toTypedArray()))
    }

    private fun text(name: String, value: String) = item(name, TEXT, value.toByteArray())

    private fun item(name: String, kind: Int, value: ByteArray) =
        Mp4.box(name, Mp4.box("data", ByteBuffer.allocate(8).putInt(kind).putInt(0).array(), value))
}

private fun ByteArray.from(at: Int): ByteBuffer = ByteBuffer.wrap(this, at, size - at).slice()

/** Takes the FLAC sound out of a fragmented MP4, which is how HLS and DASH carry it. Nothing is decoded. */
internal object FlacFromMp4 {
    private const val STREAMINFO = 0

    fun isOne(file: File): Boolean = RandomAccessFile(file, "r").use { input ->
        val boxes = runCatching { Mp4.boxes(input) }.getOrNull() ?: return false
        val moov = boxes.firstOrNull { it.type == "moov" } ?: return false
        boxes.any { it.type == "moof" } && description(Mp4.read(input, moov)) != null
    }

    /** The `dfLa` box's metadata blocks. */
    private fun description(moov: ByteArray): ByteArray? {
        val stsd = Mp4.find(moov, "trak", "mdia", "minf", "stbl", "stsd", from = 8) ?: return null
        val entry = Mp4.find(moov, "fLaC", from = stsd.body.toInt() + 8, until = stsd.end.toInt()) ?: return null
        // A sound entry has 28 bytes of its own before the boxes inside it; `dfLa` has version and flags.
        val box = Mp4.find(moov, "dfLa", from = entry.body.toInt() + 28, until = entry.end.toInt()) ?: return null
        return moov.copyOfRange(box.body.toInt() + 4, box.end.toInt())
    }

    fun take(from: File, to: File) {
        RandomAccessFile(from, "r").use { file ->
            val boxes = Mp4.boxes(file)
            val moov = Mp4.read(file, boxes.first { it.type == "moov" })
            val blocks = blocks(description(moov) ?: throw IOException("no FLAC in it"))
            val defaults = Mp4.find(moov, "mvex", "trex", from = 8)?.let { moov.from(it.body.toInt() + 12) }
            val runs = boxes.filter { it.type == "moof" }.flatMap { runs(Mp4.read(file, it), it.start, defaults?.getInt(0) ?: 0, defaults?.getInt(4) ?: 0) }
            if (runs.isEmpty()) throw IOException("no sound in it")
            to.outputStream().buffered(1 shl 16).use { out ->
                FlacFile.writeHead(out, withLength(blocks, runs.sumOf { it.samples }))
                for (run in runs) {
                    file.seek(run.start)
                    copyRest(file, out, run.start + run.bytes)
                }
            }
        }
    }

    private fun blocks(data: ByteArray): List<FlacFile.Block> {
        val buffer = ByteBuffer.wrap(data)
        val all = ArrayList<FlacFile.Block>()
        while (buffer.remaining() >= 4) {
            val head = buffer.getInt()
            val size = head and 0xFFFFFF
            if (size > buffer.remaining()) break
            all += FlacFile.Block((head ushr 24) and 0x7F, ByteArray(size).also { buffer.get(it) })
        }
        if (all.firstOrNull()?.type != STREAMINFO) throw IOException("no FLAC in it")
        return all
    }

    /** A live encoder leaves the length out of STREAMINFO, and a player would then show none. */
    private fun withLength(blocks: List<FlacFile.Block>, samples: Long): List<FlacFile.Block> {
        val info = ByteBuffer.wrap(blocks.first().data.copyOf())
        val packed = info.getLong(10)
        val mask = (1L shl 36) - 1
        if (packed and mask != 0L || samples !in 1..mask) return blocks
        info.putLong(10, packed or samples)
        return listOf(FlacFile.Block(STREAMINFO, info.array())) + blocks.drop(1)
    }

    private class Run(val start: Long, val bytes: Long, val samples: Long)

    private fun runs(moof: ByteArray, moofStart: Long, trexDuration: Int, trexSize: Int): List<Run> {
        val traf = Mp4.find(moof, "traf", from = 8) ?: return emptyList()
        val inside = Mp4.boxes(moof, traf.body.toInt(), traf.end.toInt())
        val head = moof.from(inside.first { it.type == "tfhd" }.body.toInt())
        val has = head.getInt()
        head.getInt() // the track
        val base = if (has and 0x1 != 0) head.getLong() else moofStart
        if (has and 0x2 != 0) head.getInt()
        val duration = if (has and 0x8 != 0) head.getInt() else trexDuration
        val size = if (has and 0x10 != 0) head.getInt() else trexSize
        var next = base
        return inside.filter { it.type == "trun" }.map { box ->
            val run = moof.from(box.body.toInt())
            val flags = run.getInt()
            val count = run.getInt()
            val start = if (flags and 0x1 != 0) base + run.getInt() else next
            if (flags and 0x4 != 0) run.getInt()
            var bytes = 0L
            var samples = 0L
            repeat(count) {
                samples += if (flags and 0x100 != 0) run.getInt() else duration
                bytes += if (flags and 0x200 != 0) run.getInt() else size
                if (flags and 0x400 != 0) run.getInt()
                if (flags and 0x800 != 0) run.getInt()
            }
            next = start + bytes
            Run(start, bytes, samples)
        }
    }
}
