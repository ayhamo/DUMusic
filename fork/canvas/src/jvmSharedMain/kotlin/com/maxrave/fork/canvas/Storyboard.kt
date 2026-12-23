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

/** YouTube's preview pictures: sheets of small frames, one every [intervalMs]. */
internal data class Storyboard(
    private val url: String,
    private val level: Int,
    private val name: String,
    private val signature: String,
    val width: Int,
    val height: Int,
    val count: Int,
    val columns: Int,
    val rows: Int,
    val intervalMs: Long,
) {
    val perSheet: Int get() = columns * rows
    val sheets: Int get() = (count + perSheet - 1) / perSheet

    fun sheet(index: Int): String =
        url.replace("\$L", level.toString()).replace("\$N", name.replace("\$M", index.toString())) +
            "&sigh=" + signature.replace("$", "%24")

    /** The frames of sheet [index] as the judge's grids. */
    fun frames(
        index: Int,
        sheet: GreyPicture,
    ): List<IntArray> =
        (0 until minOf(perSheet, count - index * perSheet)).mapNotNull { i ->
            val x = i % columns * width
            val y = i / columns * height
            if (x + width > sheet.width || y + height > sheet.height) null else StoryboardJudge.grid(sheet.values, sheet.width, x, y, width, height)
        }

    companion object {
        /** The largest size in a player answer's spec: "url|w#h#count#columns#rows#interval#name#signature|…". */
        fun parse(
            spec: String?,
            lengthMs: Long,
        ): Storyboard? {
            val levels = spec?.split('|')?.takeIf { it.size >= 2 } ?: return null
            val fields = levels.last().split('#').takeIf { it.size >= 8 } ?: return null
            val numbers = fields.take(6).map { it.toIntOrNull() ?: return null }
            val (width, height, count, columns, rows) = numbers
            if (listOf(width, height, count, columns, rows).any { it <= 0 }) return null
            val interval = numbers[5].toLong().takeIf { it > 0 } ?: (lengthMs / count)
            if (interval <= 0) return null
            return Storyboard(levels[0], levels.size - 2, fields[6], fields[7], width, height, count, columns, rows, interval)
        }
    }
}
