/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.check

/** Big-endian reads. Past the end they throw, which [FileHead] takes as "not said". */
internal class Bytes(val raw: ByteArray) {
    val size get() = raw.size

    fun u8(at: Int) = raw[at].toInt() and 0xff

    fun u16(at: Int) = (u8(at) shl 8) or u8(at + 1)

    fun u32(at: Int) = (u16(at).toLong() shl 16) or u16(at + 2).toLong()

    fun u64(at: Int) = (u32(at) shl 32) or u32(at + 4)

    /** Little-endian, for WAV. */
    fun le16(at: Int) = u8(at) or (u8(at + 1) shl 8)

    fun le32(at: Int) = le16(at).toLong() or (le16(at + 2).toLong() shl 16)

    fun tag(at: Int, length: Int = 4): String = if (at < 0 || at + length > size) "" else String(raw, at, length, Charsets.ISO_8859_1)
}
