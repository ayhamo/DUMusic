/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.tags

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/** Text that doesn't say how it is encoded: UTF-8 or UTF-16, else the old Windows encoding. */
internal fun decodeText(bytes: ByteArray): String {
    val unsigned = bytes.take(2).map { it.toInt() and 0xff }
    val text = if (unsigned == listOf(0xff, 0xfe) || unsigned == listOf(0xfe, 0xff)) {
        String(bytes, Charsets.UTF_16)
    } else {
        try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }
    }
    return text.removePrefix("\uFEFF")
}
