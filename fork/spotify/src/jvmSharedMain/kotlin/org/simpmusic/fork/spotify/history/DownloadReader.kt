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
package org.simpmusic.fork.spotify.history

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeToSequence
import org.simpmusic.fork.spotify.http.SpotifyJson
import java.io.InputStream
import java.io.PushbackInputStream
import java.util.zip.ZipInputStream

/** Finds the history files in a download and reads them row by row: an extended history can be 100 MB of text. */
internal object DownloadReader {
    /** Hands every file of [kind] in [file] to [onFile]. Its rows can only be read inside [onFile], once. */
    suspend fun forEach(file: DownloadFile, kind: HistoryKind, onFile: suspend (name: String, plays: Sequence<HistoryPlay>) -> Unit) {
        file.open().use { raw ->
            val input = PushbackInputStream(raw.buffered(), 3)
            // By its first bytes: Android often gives a picked file another name.
            if (!input.startsWith('P'.code.toByte(), 'K'.code.toByte())) {
                if (HistoryKind.of(file.name) == kind) onFile(file.name, plays(input, kind))
                return
            }
            val zip = ZipInputStream(input)
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory && HistoryKind.of(entry.name) == kind) {
                    onFile(entry.name.substringAfterLast('/'), plays(PushbackInputStream(zip, 3), kind))
                }
            }
        }
    }

    /** Damage in the file is thrown while the rows are read, not before. */
    @OptIn(ExperimentalSerializationApi::class)
    private fun plays(input: PushbackInputStream, kind: HistoryKind): Sequence<HistoryPlay> = sequence {
        val mark = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) // a UTF-8 byte order mark
        if (input.startsWith(*mark)) input.skipFully(mark.size)
        yieldAll(SpotifyJson.decodeToSequence<JsonElement>(input, DecodeSequenceMode.ARRAY_WRAPPED))
    }.filterIsInstance<JsonObject>().mapNotNull { HistoryPlay.read(it, kind) }

    private fun PushbackInputStream.startsWith(vararg expected: Byte): Boolean {
        val head = ByteArray(expected.size)
        var length = 0
        while (length < head.size) {
            val read = read(head, length, head.size - length)
            if (read < 0) break
            length += read
        }
        if (length > 0) unread(head, 0, length)
        return length == head.size && head.contentEquals(expected)
    }

    private fun InputStream.skipFully(count: Int) = repeat(count) { read() }
}
