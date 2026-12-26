/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.match

import org.simpmusic.fork.spotify.model.YouTubeArtist

data class YouTubeAlbum(val browseId: String, val title: String, val artists: List<String>)

/** Decides which search result is the wanted album or artist. Null when none surely is. */
object PageJudge {
    /** The same name by the same artist; a deluxe or remastered edition only when the exact one isn't there. */
    fun album(title: String, artists: List<String>, results: List<YouTubeAlbum>): YouTubeAlbum? {
        val wantedArtists = ArtistNames.all(artists)
        val sameArtist = results.filter { result -> ArtistNames.all(result.artists).any { it in wantedArtists } }
        val name = withoutKind(title)
        val wanted = SongTitle(name)
        return sameArtist.firstOrNull { plainText(withoutKind(it.title)) == plainText(name) }
            ?: sameArtist.firstOrNull { wanted.isSameAlbum(SongTitle(withoutKind(it.title))) }
    }

    /** The only artist of this name. Two of one name can't be told apart here. */
    fun artist(name: String, results: List<YouTubeArtist>): YouTubeArtist? =
        results.filter { it.channelId != null && isSameArtist(name, it) }.distinctBy { it.channelId }.singleOrNull()

    fun isSameArtist(name: String, artist: YouTubeArtist): Boolean =
        ArtistNames.plain(name).let { it.isNotEmpty() && it == ArtistNames.plain(artist.name) }

    /** "(Blue Album)" and "(Green Album)" are two albums, "(Deluxe Edition)" is the same one. */
    private fun SongTitle.isSameAlbum(other: SongTitle) =
        name == other.name && versions == other.versions && numbers == other.numbers && otherNotes == other.otherNotes

    /** Apple writes "Name - Single" and "Name - EP". */
    fun withoutKind(title: String): String = title.removeSuffix(" - Single").removeSuffix(" - EP")
}
