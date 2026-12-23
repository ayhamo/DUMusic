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

/** WebM and Matroska: https://www.matroska.org/technical/elements.html */
internal fun readMatroska(file: Window, found: TagCollector) {
    val segment = file.elements().find { it.id == SEGMENT }?.body ?: return
    for (element in segment.elements()) {
        when (element.id) {
            INFO -> readInfo(element.body, found)
            TAGS -> element.body.elements().filter { it.id == TAG }.forEach { readTag(it.body, found) }
            ATTACHMENTS -> element.body.elements().filter { it.id == ATTACHED_FILE }.forEach { attached ->
                val data = attached.body.elements().find { it.id == FILE_DATA }
                if (data != null) found.add(Picture(isFrontCover = false) { data.body.bytes() })
            }
        }
    }
}

private class Element(val id: Long, val body: Window)

private fun Window.elements(): Sequence<Element> = sequence {
    var at = 0L
    while (at + 2 <= size) {
        val idWidth = widthAt(at)
        val sizeWidth = widthAt(at + idWidth)
        val mask = (1L shl (7 * sizeWidth)) - 1
        val length = number(at + idWidth, sizeWidth) and mask
        val start = at + idWidth + sizeWidth
        // All ones means "unknown": live recordings do that, and it then goes on to the end.
        val body = if (length == mask) part(start) else part(start, minOf(length, size - start))
        yield(Element(number(at, idWidth), body))
        at = start + body.size
    }
}

/** The number of zero bits in front says how many bytes follow. */
private fun Window.widthAt(at: Long): Int {
    val first = number(at, 1).toInt()
    if (first == 0) throw BadTag()
    return Integer.numberOfLeadingZeros(first) - 23
}

private fun readInfo(info: Window, found: TagCollector) {
    var nanosPerTick = 1_000_000L
    var ticks = 0.0
    for (element in info.elements()) {
        when (element.id) {
            TIMESTAMP_SCALE -> nanosPerTick = element.body.number(0, element.body.size.toInt())
            DURATION -> ticks = element.body.float()
            TITLE -> found.add("TITLE", element.body.bytes().decodeToString())
        }
    }
    found.durationMs = (ticks * nanosPerTick / 1_000_000).toLong()
}

private fun Window.float(): Double =
    if (size == 4L) Float.fromBits(number(0, 4).toInt()).toDouble() else Double.fromBits(number(0, 8))

private fun readTag(tag: Window, found: TagCollector) {
    val elements = tag.elements().toList()
    val level = elements.find { it.id == TARGETS }?.body?.elements()?.find { it.id == TARGET_LEVEL }
        ?.let { it.body.number(0, it.body.size.toInt()) }
    for (simple in elements.filter { it.id == SIMPLE_TAG }) {
        val parts = simple.body.elements().toList()
        val name = parts.find { it.id == TAG_NAME }?.body?.bytes()?.decodeToString() ?: continue
        val value = parts.find { it.id == TAG_STRING }?.body?.bytes()?.decodeToString() ?: continue
        // At level 50 "TITLE" is the album's.
        val field = if (level == 50L) ALBUM_FIELDS[name.uppercase()] ?: name else FIELDS[name.uppercase()] ?: name
        found.add(field, value)
    }
}

private val ALBUM_FIELDS = mapOf("TITLE" to "ALBUM", "ARTIST" to "ALBUMARTIST")
private val FIELDS = mapOf("ALBUM_ARTIST" to "ALBUMARTIST", "PART_NUMBER" to "TRACKNUMBER", "DATE_RELEASED" to "DATE", "DATE_RECORDED" to "DATE")

private const val SEGMENT = 0x18538067L
private const val INFO = 0x1549A966L
private const val TIMESTAMP_SCALE = 0x2AD7B1L
private const val DURATION = 0x4489L
private const val TITLE = 0x7BA9L
private const val TAGS = 0x1254C367L
private const val TAG = 0x7373L
private const val TARGETS = 0x63C0L
private const val TARGET_LEVEL = 0x68CAL
private const val SIMPLE_TAG = 0x67C8L
private const val TAG_NAME = 0x45A3L
private const val TAG_STRING = 0x4487L
private const val ATTACHMENTS = 0x1941A469L
private const val ATTACHED_FILE = 0x61A7L
private const val FILE_DATA = 0x465CL
