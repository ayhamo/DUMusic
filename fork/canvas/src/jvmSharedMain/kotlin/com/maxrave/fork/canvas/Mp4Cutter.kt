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

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.nio.ByteBuffer

/** A cut clip. [startSec]: where its first frame is in the video. [frameTimesMs]: each frame in the order shown. */
internal class CutClip(
    val bytes: ByteArray,
    val startSec: Double,
    val frameTimesMs: LongArray,
)

/**
 * Makes a plain MP4 out of a DASH stream's header and a few fragments, without decoding anything. The clip begins on
 * the key frame at or before the wanted start and its times begin at 0, so players can loop it like any other file.
 */
internal object Mp4Cutter {
    private const val NOT_A_KEY_FRAME = 0x10000

    private class Sample(
        val offset: Int,
        val size: Int,
        val decodeTime: Long,
        val duration: Long,
        val shift: Long,
        val key: Boolean,
    ) {
        val shownAt get() = decodeTime + shift
    }

    /** A box inside [data]: its content is [start] until [end]. */
    private class Box(
        val type: String,
        val start: Int,
        val end: Int,
    )

    fun cut(
        header: ByteArray,
        fragments: ByteArray,
        startSec: Double,
        endSec: Double,
    ): CutClip {
        val movie = header.child(Box("", 0, header.size), "moov")
        val track = header.child(movie, "trak")
        val media = header.child(track, "mdia")
        val mediaHeader = header.child(media, "mdhd")
        val timescale = ByteBuffer.wrap(header).getInt(mediaHeader.start + if (header[mediaHeader.start].toInt() == 0) 12 else 20).unsigned()
        val table = header.child(header.child(media, "minf"), "stbl")
        val description = header.child(table, "stsd")
        val trackHeader = header.child(track, "tkhd")
        val defaults = header.child(header.child(movie, "mvex"), "trex")

        val samples = readSamples(fragments, ByteBuffer.wrap(header, defaults.start, defaults.end - defaults.start).slice())
        val first =
            samples.indices.lastOrNull { samples[it].key && samples[it].shownAt <= startSec * timescale }
                ?: samples.indexOfFirst { it.key }.takeIf { it >= 0 }
                ?: throw IOException("no key frame")
        val zero = samples[first].shownAt
        val kept = samples.drop(first).takeWhile { it.shownAt < endSec * timescale }
        if (kept.isEmpty()) throw IOException("no frames in the part")
        return CutClip(
            bytes = write(kept, zero, timescale, fragments, header.boxBytes(description), header.copyOfRange(trackHeader.end - 8, trackHeader.end)),
            startSec = zero / timescale.toDouble(),
            frameTimesMs = LongArray(kept.size) { (kept[it].shownAt - zero) * 1000 / timescale }.apply { sort() },
        )
    }

    private fun readSamples(
        data: ByteArray,
        defaults: ByteBuffer,
    ): List<Sample> {
        val buffer = ByteBuffer.wrap(data)
        val samples = ArrayList<Sample>()
        for (fragment in data.boxes(0, data.size)) {
            if (fragment.type != "moof") continue
            val run = data.child(fragment, "traf")
            var defaultDuration = defaults.getInt(12).unsigned()
            var defaultSize = defaults.getInt(16)
            var defaultFlags = defaults.getInt(20)
            val fragmentHeader = data.child(run, "tfhd")
            val present = buffer.getInt(fragmentHeader.start) and 0xFFFFFF
            var at = fragmentHeader.start + 8
            if (present and 0x1 != 0) throw IOException("absolute offsets")
            if (present and 0x2 != 0) at += 4
            if (present and 0x8 != 0) defaultDuration = buffer.getInt(at).unsigned().also { at += 4 }
            if (present and 0x10 != 0) defaultSize = buffer.getInt(at).also { at += 4 }
            if (present and 0x20 != 0) defaultFlags = buffer.getInt(at)

            val timeBox = data.child(run, "tfdt")
            var time = if (data[timeBox.start].toInt() == 0) buffer.getInt(timeBox.start + 4).unsigned() else buffer.getLong(timeBox.start + 4)
            var offset = fragment.end + 8 // the mdat right after, unless the run says otherwise
            for (box in data.boxes(run.start, run.end)) {
                if (box.type != "trun") continue
                val flags = buffer.getInt(box.start) and 0xFFFFFF
                val count = buffer.getInt(box.start + 4)
                at = box.start + 8
                if (flags and 0x1 != 0) offset = fragment.start - 8 + buffer.getInt(at).also { at += 4 }
                val firstFlags = if (flags and 0x4 != 0) buffer.getInt(at).also { at += 4 } else null
                for (i in 0 until count) {
                    val duration = if (flags and 0x100 != 0) buffer.getInt(at).unsigned().also { at += 4 } else defaultDuration
                    val size = if (flags and 0x200 != 0) buffer.getInt(at).also { at += 4 } else defaultSize
                    val own = if (flags and 0x400 != 0) buffer.getInt(at).also { at += 4 } else defaultFlags
                    val sampleFlags = if (i == 0 && firstFlags != null) firstFlags else own
                    val shift = if (flags and 0x800 != 0) buffer.getInt(at).toLong().also { at += 4 } else 0L
                    if (size < 0 || offset < 0 || offset + size > data.size) throw IOException("a frame outside the fragments")
                    samples += Sample(offset, size, time, duration, shift, sampleFlags and NOT_A_KEY_FRAME == 0)
                    offset += size
                    time += duration
                }
            }
        }
        return samples
    }

    private fun write(
        samples: List<Sample>,
        zero: Long,
        timescale: Long,
        data: ByteArray,
        description: ByteArray,
        pictureSize: ByteArray,
    ): ByteArray {
        val length = samples.sumOf { it.duration }
        val matrix = intArrayOf(0x10000, 0, 0, 0, 0x10000, 0, 0, 0, 0x40000000)
        val lead = zero - samples.first().decodeTime

        // Written twice: the frames' offset is only known once the header's size is.
        fun movie(framesAt: Int) =
            box("moov") {
                full("mvhd") {
                    ints(0, 0, timescale.toInt(), length.toInt(), 0x10000, 0x1000000, 0, 0)
                    ints(*matrix)
                    ints(0, 0, 0, 0, 0, 0, 2)
                }
                box("trak") {
                    full("tkhd", flags = 3) {
                        ints(0, 0, 1, 0, length.toInt(), 0, 0, 0, 0)
                        ints(*matrix)
                        write(pictureSize)
                    }
                    box("mdia") {
                        full("mdhd") { ints(0, 0, timescale.toInt(), length.toInt(), 0x55C40000) }
                        full("hdlr") {
                            ints(0)
                            writeBytes("vide")
                            ints(0, 0, 0)
                            writeByte(0)
                        }
                        box("minf") {
                            full("vmhd", flags = 1) { ints(0, 0) }
                            box("dinf") {
                                full("dref") {
                                    ints(1)
                                    full("url ", flags = 1) {}
                                }
                            }
                            box("stbl") {
                                write(description)
                                full("stts") { runs(samples.map { it.duration.toInt() }) }
                                full("ctts", version = 1) { runs(samples.map { (it.shift - lead).toInt() }) }
                                full("stss") {
                                    val keys = samples.indices.filter { samples[it].key }.map { it + 1 }
                                    ints(keys.size, *keys.toIntArray())
                                }
                                full("stsc") { ints(1, 1, samples.size, 1) }
                                full("stsz") { ints(0, samples.size, *samples.map { it.size }.toIntArray()) }
                                full("stco") { ints(1, framesAt) }
                            }
                        }
                    }
                }
            }

        val type =
            box("ftyp") {
                writeBytes("isom")
                ints(0x200)
                writeBytes("isomiso2avc1mp41")
            }
        val framesAt = type.size + movie(0).size + 8
        val out = ByteArrayOutputStream(framesAt + samples.sumOf { it.size })
        out.write(type)
        out.write(movie(framesAt))
        DataOutputStream(out).run {
            writeInt(samples.sumOf { it.size } + 8)
            writeBytes("mdat")
        }
        samples.forEach { out.write(data, it.offset, it.size) }
        return out.toByteArray()
    }

    private fun box(
        type: String,
        content: DataOutputStream.() -> Unit,
    ): ByteArray {
        val inside = ByteArrayOutputStream().also { DataOutputStream(it).content() }.toByteArray()
        return ByteBuffer.allocate(8 + inside.size).putInt(8 + inside.size).put(type.toByteArray(Charsets.ISO_8859_1)).put(inside).array()
    }

    private fun DataOutputStream.box(
        type: String,
        content: DataOutputStream.() -> Unit,
    ) = write(Mp4Cutter.box(type, content))

    private fun DataOutputStream.full(
        type: String,
        version: Int = 0,
        flags: Int = 0,
        content: DataOutputStream.() -> Unit,
    ) = box(type) {
        writeInt(version shl 24 or flags)
        content()
    }

    private fun DataOutputStream.ints(vararg values: Int) = values.forEach(::writeInt)

    /** Equal neighbours as "count, value". */
    private fun DataOutputStream.runs(values: List<Int>) {
        val runs = ArrayList<IntArray>()
        values.forEach { value -> if (runs.lastOrNull()?.get(1) == value) runs.last()[0]++ else runs += intArrayOf(1, value) }
        writeInt(runs.size)
        runs.forEach { ints(*it) }
    }

    private fun ByteArray.boxes(
        from: Int,
        to: Int,
    ): List<Box> {
        val buffer = ByteBuffer.wrap(this)
        val found = ArrayList<Box>()
        var at = from
        while (at + 8 <= to) {
            val size = buffer.getInt(at).unsigned()
            if (size < 8 || at + size > to) break
            found += Box(String(this, at + 4, 4, Charsets.ISO_8859_1), at + 8, (at + size).toInt())
            at += size.toInt()
        }
        return found
    }

    private fun ByteArray.child(
        parent: Box,
        type: String,
    ): Box = boxes(parent.start, parent.end).find { it.type == type } ?: throw IOException("no $type box")

    private fun ByteArray.boxBytes(box: Box): ByteArray = copyOfRange(box.start - 8, box.end)
}
