/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

import com.maxrave.domain.data.model.metadata.LineSide
import org.simpmusic.lyrics.domain.Lyrics

internal enum class SingerType { PERSON, GROUP, OTHER }

/** Who sings a line: a TTML agent, or the "v1:" mark of enhanced LRC. */
internal data class Singer(
    val id: String,
    val type: SingerType = typeOf(id),
) {
    companion object {
        /** Apple's ids, for a file that names a singer without its type. */
        fun typeOf(id: String): SingerType =
            when {
                id == "v1000" || id.startsWith("g") -> SingerType.GROUP
                id == "v2000" || id.startsWith("o") -> SingerType.OTHER
                else -> SingerType.PERSON
            }
    }
}

/**
 * A side per line, null without a singer. The first singer stands on the left and the side changes each time
 * the singer does; a group is centred.
 * Follows Metrolist's LyricsUtils (GPL-3.0) and YouLyPlus, where the sides come from (https://github.com/ibratabian17/YouLyPlus,
 * © 2025 Ibra Al Tabian, MIT: its versions before 2026-11-23, see licenses/YouLyPlus-MIT.txt), changed for DUMusic, 2026.
 */
internal fun assignSides(singers: List<Singer?>): List<LineSide?> {
    var last: Singer? = null
    var side = LineSide.LEFT
    val sides =
        singers.map { singer ->
            when {
                singer == null -> null
                singer.type == SingerType.GROUP -> LineSide.CENTER
                else -> {
                    when (last?.id) {
                        null -> side = if (singer.type == SingerType.OTHER) LineSide.RIGHT else LineSide.LEFT
                        singer.id -> Unit
                        else -> side = side.opposite()
                    }
                    last = singer
                    side
                }
            }
        }
    val standing = sides.filter { it == LineSide.LEFT || it == LineSide.RIGHT }
    val mostlyRight = standing.isNotEmpty() && standing.count { it == LineSide.RIGHT } >= standing.size * MOSTLY_RIGHT
    return if (mostlyRight) sides.map { it?.opposite() } else sides
}

/** The lines on their singers' sides, when at least two singers face each other. A song with one singer is left as it is. */
internal fun List<Lyrics.LyricsX.Line>.withSides(singers: List<Singer?>): List<Lyrics.LyricsX.Line> {
    val sides = assignSides(singers)
    if (LineSide.LEFT !in sides || LineSide.RIGHT !in sides) return this
    return mapIndexed { index, line -> line.copy(side = sides[index]) }
}

/** The same for a file of the user's own, which names its singers "v1", "v2" and so on. */
fun List<Lyrics.LyricsX.Line>.withSidesOf(singerIds: List<String?>): List<Lyrics.LyricsX.Line> =
    withSides(singerIds.map { id -> id?.let { Singer(it) } })

private fun LineSide.opposite(): LineSide =
    when (this) {
        LineSide.LEFT -> LineSide.RIGHT
        LineSide.RIGHT -> LineSide.LEFT
        LineSide.CENTER -> LineSide.CENTER
    }

private const val MOSTLY_RIGHT = 0.85
