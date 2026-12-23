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
package org.simpmusic.lyrics.fork

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.simpmusic.lyrics.parser.SungLine
import org.simpmusic.lyrics.parser.TimedPiece
import kotlin.math.roundToLong

@Serializable
private class WordLine(
    @SerialName("ts") val start: Double,
    @SerialName("te") val end: Double,
    @SerialName("l") val pieces: List<Piece> = emptyList(),
)

/** [offset] counts from the start of the line. The text brings its own spaces. */
@Serializable
private class Piece(
    @SerialName("c") val text: String,
    @SerialName("o") val offset: Double,
)

@Serializable
private class TextLine(
    val text: String = "",
    val time: Time,
)

@Serializable
private class Time(
    val total: Double,
)

/** Musixmatch's "richsync". Empty when it cannot be read. */
internal fun parseMusixmatchWords(body: String): List<SungLine> {
    val lines = runCatching { musixmatchJson.decodeFromString<List<WordLine>>(body) }.getOrNull() ?: return emptyList()
    return lines
        .map { line ->
            val start = line.start.toMilliseconds()
            var latest = start
            val pieces =
                line.pieces.filter { it.text.isNotEmpty() }.map { piece ->
                    // A piece written after another is never sung before it.
                    latest = maxOf(latest, (line.start + piece.offset).toMilliseconds())
                    TimedPiece(latest, piece.text)
                }
            SungLine(start, maxOf(start, line.end.toMilliseconds()), pieces)
        }.filter { it.text.isNotEmpty() }
        .sortedBy { it.startMs }
}

/** Musixmatch's "subtitle". A line without words is a pause: it only ends the line before it. */
internal fun parseMusixmatchLines(body: String): List<SungLine> {
    val lines = runCatching { musixmatchJson.decodeFromString<List<TextLine>>(body) }.getOrNull() ?: return emptyList()
    val starts = lines.map { it.time.total.toMilliseconds() }
    return lines
        .mapIndexed { index, line ->
            SungLine(starts[index], starts.getOrNull(index + 1) ?: starts[index], listOf(TimedPiece(starts[index], line.text)))
        }.filter { it.text.isNotEmpty() }
}

private fun Double.toMilliseconds(): Long = (this * 1_000).roundToLong()
