/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
