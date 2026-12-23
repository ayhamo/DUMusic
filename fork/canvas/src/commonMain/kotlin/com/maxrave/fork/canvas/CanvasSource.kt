/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

/** Where the moving picture behind the player can come from. [id] is what settings store. */
enum class CanvasSource(
    val id: String,
) {
    MUSIC_VIDEO("video"),
    SPOTIFY("spotify"),
    APPLE("apple"),
    ;

    companion object {
        /** SimpMusic asks Apple before Spotify; a loop from the song's own video goes first. */
        val DEFAULT_ORDER = listOf(MUSIC_VIDEO, APPLE, SPOTIFY)

        fun of(id: String?): CanvasSource? = entries.find { it.id == id?.trim() }

        /** A stored order. Unknown names are dropped, and sources it leaves out follow in the [default] order. */
        fun parseOrder(
            stored: String?,
            default: List<CanvasSource> = DEFAULT_ORDER,
        ): List<CanvasSource> {
            val named = stored.orEmpty().split(',').mapNotNull(::of).distinct()
            return named + (default - named.toSet())
        }

        fun storeOrder(order: List<CanvasSource>): String = order.joinToString(",") { it.id }
    }
}

/**
 * The first source in [order] with a picture that has not [failed] to play. Null while one before it is still
 * [pending], so a later source never shows for a moment and then gives way.
 */
fun selectCanvas(
    found: Map<CanvasSource, String?>,
    order: List<CanvasSource>,
    failed: Set<String> = emptySet(),
    pending: Set<CanvasSource> = emptySet(),
): String? {
    for (source in order) {
        if (source in pending) return null
        val url = found[source] ?: continue
        if (url !in failed) return url
    }
    return null
}
