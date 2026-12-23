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
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class Mp4CutterTest {
    private fun box(
        type: String,
        content: DataOutputStream.() -> Unit,
    ): ByteArray {
        val inside = ByteArrayOutputStream().also { DataOutputStream(it).content() }.toByteArray()
        return ByteBuffer.allocate(8 + inside.size).putInt(8 + inside.size).put(type.toByteArray()).put(inside).array()
    }

    private fun DataOutputStream.ints(vararg values: Int) = values.forEach(::writeInt)

    // 1000 ticks a second, 100 ticks a frame.
    private val header =
        box("moov") {
            write(
                box("trak") {
                    write(box("tkhd") { ints(*IntArray(19), 1280 shl 16, 720 shl 16) })
                    write(
                        box("mdia") {
                            write(box("mdhd") { ints(0, 0, 0, 1000, 0, 0) })
                            write(box("minf") { write(box("stbl") { write(box("stsd") { ints(0, 1, 42) }) }) })
                        },
                    )
                },
            )
            write(box("mvex") { write(box("trex") { ints(0, 1, 1, 100, 0, 0x10000) }) })
        }

    /** Ten frames from [time], the first a key frame, each two bytes holding its number, shown two frames late. */
    private fun fragment(
        number: Int,
        time: Int,
    ): ByteArray {
        fun moof(size: Int) =
            box("moof") {
                write(
                    box("traf") {
                        write(box("tfhd") { ints(0x20000, 1) })
                        write(box("tfdt") { ints(0, time) })
                        write(
                            box("trun") {
                                ints(0xA05, 10, size + 8, 0)
                                repeat(10) { ints(2, 200) }
                            },
                        )
                    },
                )
            }
        return moof(moof(0).size) + box("mdat") { repeat(10) { writeShort(number * 10 + it) } }
    }

    @Test
    fun cutsFromTheKeyFrameBeforeTheStart() {
        val fragments = fragment(0, 5000) + fragment(1, 6000)
        val clip = Mp4Cutter.cut(header, fragments, startSec = 6.5, endSec = 6.9)

        assertEquals(6.2, clip.startSec)
        assertContentEquals(LongArray(7) { it * 100L }, clip.frameTimesMs)

        val bytes = ByteBuffer.wrap(clip.bytes)
        val offsetBox = find(clip.bytes, "stco")
        val framesAt = bytes.getInt(offsetBox + 12)
        assertEquals(10, bytes.getShort(framesAt).toInt())
        assertEquals(16, bytes.getShort(framesAt + 12).toInt())
        assertEquals(framesAt + 14, clip.bytes.size)
        assertEquals(42, bytes.getInt(find(clip.bytes, "stsd") + 12))
    }

    @Test
    fun startsInTheMiddleOfNothingWithTheFirstKeyFrame() {
        val clip = Mp4Cutter.cut(header, fragment(0, 5000), startSec = 0.0, endSec = 5.45)
        assertEquals(5.2, clip.startSec)
        assertEquals(3, clip.frameTimesMs.size)
    }

    private fun find(
        bytes: ByteArray,
        type: String,
    ): Int = String(bytes, Charsets.ISO_8859_1).indexOf(type)
}
