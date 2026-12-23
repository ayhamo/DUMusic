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
package org.simpmusic.fork.sources.tags

/** WAV: chunks with little-endian sizes; tags in `LIST/INFO` or an ID3 tag of its own. */
internal fun readWav(file: Window, found: TagCollector) {
    var bytesPerSecond = 0L
    for ((name, chunk) in file.chunks(from = 12, little = true)) {
        when (name) {
            "fmt " -> {
                found.sampleRate = chunk.numberLittle(4, 4).toInt()
                bytesPerSecond = chunk.numberLittle(8, 4)
                found.bitDepth = chunk.numberLittle(14, 2).toInt()
            }
            "data" -> if (bytesPerSecond > 0) found.durationMs = chunk.size * 1000 / bytesPerSecond
            "LIST" -> if (chunk.latin(0, 4) == "INFO") {
                for ((field, value) in chunk.chunks(from = 4, little = true)) {
                    INFO[field]?.let { found.add(it, decodeText(value.bytes())) }
                }
            }
            "id3 ", "ID3 " -> readId3(chunk, found)
        }
    }
}

/** AIFF: the same with big-endian sizes. */
internal fun readAiff(file: Window, found: TagCollector) {
    for ((name, chunk) in file.chunks(from = 12, little = false)) {
        when (name) {
            "COMM" -> {
                val rate = extended(chunk.number(8, 2), chunk.number(10, 8))
                found.bitDepth = chunk.number(6, 2).toInt()
                found.sampleRate = rate.toInt()
                if (rate > 0) found.durationMs = (chunk.number(2, 4) * 1000 / rate).toLong()
            }
            "NAME" -> found.add("TITLE", decodeText(chunk.bytes()))
            "AUTH" -> found.add("ARTIST", decodeText(chunk.bytes()))
            "ID3 " -> readId3(chunk, found)
        }
    }
}

private fun Window.chunks(from: Long, little: Boolean): Sequence<Pair<String, Window>> = sequence {
    var at = from
    while (at + 8 <= size) {
        val length = if (little) numberLittle(at + 4, 4) else number(at + 4, 4)
        // A file that was cut off, or never finished recording, says more than it has.
        yield(latin(at, 4) to part(at + 8, minOf(length, size - at - 8)))
        at += 8 + length + (length and 1)
    }
}

/** An 80-bit float, which is how AIFF writes its sampling rate. */
private fun extended(exponent: Long, mantissa: Long): Double =
    Math.scalb((mantissa ushr 11).toDouble(), (exponent and 0x7fff).toInt() - 16_383 - 52)

private val INFO = mapOf(
    "INAM" to "TITLE", "IART" to "ARTIST", "IPRD" to "ALBUM", "ICRD" to "DATE", "IGNR" to "GENRE", "ITRK" to "TRACKNUMBER", "IPRT" to "TRACKNUMBER",
)
