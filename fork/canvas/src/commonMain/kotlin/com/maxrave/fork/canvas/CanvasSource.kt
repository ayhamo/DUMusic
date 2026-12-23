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
