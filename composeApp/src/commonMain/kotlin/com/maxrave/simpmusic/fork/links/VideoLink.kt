/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.links

import com.eygraber.uri.Uri

/** The song or video a YouTube link opens, or null when it opens none. */
internal fun videoIdOf(link: Uri): String? {
    val path = link.pathSegments
    val id =
        when {
            path.firstOrNull() == "watch" -> link.getQueryParameter("v")
            link.host == "youtu.be" -> path.firstOrNull()
            path.firstOrNull() in ID_AFTER -> path.getOrNull(1)
            else -> null
        }
    return id?.takeIf { it.isNotBlank() && it !in NOT_IDS }
}

private val ID_AFTER = setOf("embed", "v", "live")

/** What stands in place of the id when a whole playlist or a channel's live stream is embedded. */
private val NOT_IDS = setOf("videoseries", "live_stream")
