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
package org.simpmusic.fork.spotifyapp.youtube

import com.maxrave.kotlinytmusicscraper.models.MusicTwoRowItemRenderer
import com.maxrave.kotlinytmusicscraper.models.getContinuation
import com.maxrave.kotlinytmusicscraper.models.response.BrowseResponse
import org.simpmusic.fork.spotify.sync.YouTubePlaylist

/** The playlists in the user's library, own and saved ones, without what YouTube Music puts there itself. */
internal fun BrowseResponse.firstPlaylists(): Page<YouTubePlaylist> {
    val sections = contents?.singleColumnBrowseResultsRenderer?.tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer
    val grid = sections?.contents?.firstNotNullOfOrNull { it.gridRenderer } ?: return Page(emptyList(), null, readable = false)
    return Page(grid.items.mapNotNull { it.musicTwoRowItemRenderer?.playlist() }, grid.continuations?.getContinuation(), readable = true)
}

internal fun BrowseResponse.nextPlaylists(): Page<YouTubePlaylist> {
    val grid = continuationContents?.gridContinuation ?: return Page(emptyList(), null, readable = false)
    return Page(grid.items.mapNotNull { it.musicTwoRowItemRenderer?.playlist() }, grid.continuations?.getContinuation(), readable = true)
}

/** Null for the button that makes a playlist, for liked songs, mixes, albums and saved episodes. */
private fun MusicTwoRowItemRenderer.playlist(): YouTubePlaylist? {
    val id = navigationEndpoint.browseEndpoint?.browseId?.takeIf { it.startsWith("VL") }?.removePrefix("VL") ?: return null
    if (NotTheUsers.any(id::startsWith)) return null
    return YouTubePlaylist(id, title.runs?.joinToString("") { it.text }.orEmpty())
}

private val NotTheUsers = listOf("LM", "SE", "RD", "OLAK")
