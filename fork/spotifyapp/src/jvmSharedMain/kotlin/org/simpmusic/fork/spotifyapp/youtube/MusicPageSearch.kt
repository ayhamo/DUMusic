/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.youtube

import com.maxrave.kotlinytmusicscraper.YouTube
import com.maxrave.kotlinytmusicscraper.models.AlbumItem
import com.maxrave.kotlinytmusicscraper.models.ArtistItem
import org.simpmusic.fork.spotify.match.YouTubeAlbum
import org.simpmusic.fork.spotify.model.YouTubeArtist
import org.simpmusic.fork.spotifyapp.links.PageSearch

internal class MusicPageSearch(private val youtube: YouTube) : PageSearch {
    override suspend fun albums(query: String): List<YouTubeAlbum> = youtube.search(query, YouTube.SearchFilter.FILTER_ALBUM)
        .getOrThrow().items.filterIsInstance<AlbumItem>()
        .map { album -> YouTubeAlbum(album.browseId, album.title, album.artists.orEmpty().map { it.name }) }

    override suspend fun artists(query: String): List<YouTubeArtist> = youtube.search(query, YouTube.SearchFilter.FILTER_ARTIST)
        .getOrThrow().items.filterIsInstance<ArtistItem>()
        .map { YouTubeArtist(it.title, it.id) }
}
