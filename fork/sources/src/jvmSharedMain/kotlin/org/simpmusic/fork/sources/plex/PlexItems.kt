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
package org.simpmusic.fork.sources.plex

import org.simpmusic.fork.sources.model.ArtistCredit
import org.simpmusic.fork.sources.model.FileFacts
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceAlbum
import org.simpmusic.fork.sources.model.SourceArtist
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourcePlaylist
import org.simpmusic.fork.sources.model.SourceSong
import kotlin.math.roundToInt

/** `/library/metadata/2/thumb/1700000000`, or `composite` for a playlist: a picture and no other call. */
internal val COVER_PATH = Regex("/(library|playlists)/[\\w/]+/(thumb|composite)/\\w+")

/** Plex's items as this module's. */
internal class PlexItems(private val source: String) {
    fun song(item: PlexItem): SourceSong {
        val media = item.media.firstOrNull()
        val part = media?.parts?.firstOrNull()
        return SourceSong(
            key = key(ItemKind.Song, item.ratingKey),
            title = item.title,
            artists = listOfNotNull(songArtist(item)),
            album = item.parentTitle,
            albumKey = item.parentRatingKey?.let { key(ItemKind.Album, it) },
            albumArtist = item.grandparentTitle,
            track = item.index,
            disc = item.parentIndex,
            year = item.year ?: item.parentYear,
            genres = item.genres.map { it.tag },
            durationMs = item.duration,
            cover = cover(item.thumb ?: item.parentThumb),
            file = FileFacts(part?.size, (part?.container ?: media?.container)?.lowercase(), media?.bitrate),
            playCount = item.viewCount,
            rating = ((item.userRating ?: 0.0) / 2).roundToInt().coerceIn(0, 5),
            addedAtMs = item.addedAt?.times(1000),
        )
    }

    /** Only the album's artist has a page; a track's own artist is just a name. */
    private fun songArtist(item: PlexItem): ArtistCredit? = when {
        item.originalTitle != null && item.originalTitle != item.grandparentTitle -> ArtistCredit(item.originalTitle)
        else -> credit(item.grandparentTitle, item.grandparentRatingKey)
    }

    fun album(item: PlexItem) = SourceAlbum(
        key = key(ItemKind.Album, item.ratingKey),
        name = item.title,
        artists = listOfNotNull(credit(item.parentTitle, item.parentRatingKey)),
        year = item.year,
        songCount = item.leafCount,
        cover = cover(item.thumb),
        addedAtMs = item.addedAt?.times(1000),
    )

    fun artist(item: PlexItem) = SourceArtist(key(ItemKind.Artist, item.ratingKey), item.title, item.childCount, cover(item.thumb))

    fun playlist(item: PlexItem) =
        SourcePlaylist(key(ItemKind.Playlist, item.ratingKey), item.title, item.leafCount, cover(item.composite ?: item.thumb), editable = item.smart != "true" && item.smart != "1")

    private fun credit(name: String?, id: String?) = name?.let { ArtistCredit(it, id?.let { key(ItemKind.Artist, it) }) }

    /** The picture's path on the server, which has the time it was changed in it. */
    private fun cover(path: String?) = path?.takeIf { COVER_PATH.matches(it) }?.let { key(ItemKind.Cover, it) }

    private fun key(kind: ItemKind, id: String) = SourceKey(source, kind, id)
}
