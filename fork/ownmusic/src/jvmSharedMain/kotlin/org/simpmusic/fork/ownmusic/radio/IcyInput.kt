/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic.radio

import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/** Takes the titles out of an ICY (SHOUTcast, Icecast) stream, where one may follow every [interval] bytes of sound. */
internal class IcyInput(
    private val input: InputStream,
    private val interval: Int,
    private val onTitle: (String) -> Unit,
) : InputStream() {
    private var soundLeft = interval

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
    }

    override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
        if (count == 0) return 0
        if (soundLeft == 0) {
            readTitle()
            soundLeft = interval
        }
        val read = input.read(buffer, offset, minOf(count, soundLeft))
        if (read > 0) soundLeft -= read
        return read
    }

    private fun readTitle() {
        val size = input.read() * 16
        if (size < 0) throw EOFException()
        if (size == 0) return // the title is still the same
        val bytes = ByteArray(size)
        var at = 0
        while (at < size) {
            val read = input.read(bytes, at, size - at)
            if (read < 0) throw EOFException()
            at += read
        }
        titleIn(text(bytes))?.let(onTitle)
    }

    override fun close() = input.close()

    companion object {
        /** From `StreamTitle='Artist - Song';StreamUrl='';`; a title may have quotes in it. */
        internal fun titleIn(block: String): String? {
            val from = block.indexOf(START).takeIf { it >= 0 }?.plus(START.length) ?: return null
            val end = block.indexOf("';", from).takeIf { it >= 0 } ?: block.lastIndexOf('\'').takeIf { it >= from } ?: return null
            return block.substring(from, end).trim()
        }

        /** Nothing says which encoding it is: UTF-8 when it can be that, else what old servers send. */
        internal fun text(bytes: ByteArray): String = try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            bytes.toString(Charsets.ISO_8859_1)
        }.trimEnd('\u0000')

        private const val START = "StreamTitle='"
    }
}
