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

/** MP4 and M4A: iTunes' tags in `moov/udta/meta/ilst`. `moov` may come after the audio, which is skipped. */
internal fun readMp4(file: Window, found: TagCollector) {
    val moov = file.boxes().find { it.type == "moov" }?.body ?: return
    for (box in moov.boxes()) {
        when (box.type) {
            "mvhd" -> readMovieHeader(box.body, found)
            "udta" -> box.body.boxes().find { it.type == "meta" }?.let { readMeta(it.body, found) }
        }
    }
}

private class Box(val type: String, val body: Window)

private fun Window.boxes(): Sequence<Box> = sequence {
    var at = 0L
    while (at + 8 <= size) {
        val short = number(at, 4)
        val length = when (short) {
            0L -> size - at
            1L -> number(at + 8, 8)
            else -> short
        }
        val header = if (short == 1L) 16 else 8
        yield(Box(latin(at + 4, 4), part(at + header, length - header)))
        at += length
    }
}

private fun readMovieHeader(box: Window, found: TagCollector) {
    val long = box.number(0, 1) == 1L
    val scale = box.number(if (long) 20 else 12, 4)
    val length = if (long) box.number(24, 8) else box.number(16, 4)
    if (scale > 0) found.durationMs = length * 1000 / scale
}

private fun readMeta(meta: Window, found: TagCollector) {
    val items = meta.part(4).boxes().find { it.type == "ilst" } ?: return
    items.body.boxes().forEach { item -> unlessDamaged { readItem(item, found) } }
}

private fun readItem(item: Box, found: TagCollector) {
    val parts = item.body.boxes().toList()
    val values = parts.filter { it.type == "data" }.map { it.body.part(8) }
    when (item.type) {
        "covr" -> values.forEach { value -> found.add(Picture(isFrontCover = true) { value.bytes() }) }
        "trkn" -> values.forEach { found.add("TRACKNUMBER", it.number(2, 2).toString()) }
        "disk" -> values.forEach { found.add("DISCNUMBER", it.number(2, 2).toString()) }
        "----" -> parts.find { it.type == "name" }?.let { name ->
            val field = name.body.part(4).bytes().decodeToString()
            values.forEach { found.add(field, it.bytes().decodeToString()) }
        }
        else -> FIELDS[item.type]?.let { field -> values.forEach { found.add(field, it.bytes().decodeToString()) } }
    }
}

private val FIELDS = mapOf(
    "\u00A9nam" to "TITLE",
    "\u00A9ART" to "ARTIST",
    "aART" to "ALBUMARTIST",
    "\u00A9alb" to "ALBUM",
    "\u00A9day" to "DATE",
    "\u00A9gen" to "GENRE",
    "\u00A9lyr" to "LYRICS",
)
