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
// Written for MusicFork in 2026 with code from SimpMusic.
package org.simpmusic.fork.ownmusic

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.searchResult.songs.Album
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import com.maxrave.domain.utils.LIVE_RESULT_TYPE
import org.simpmusic.fork.sources.model.ArtistCredit
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong
import org.simpmusic.fork.sources.model.SourceStation

/**
 * SimpMusic tells a song from a video by the square size in its picture's address, and shows a YouTube
 * thumbnail when there is no address at all. So an own picture always has one, and it names a size.
 */
private const val SQUARE = "?w544-h544"

/** What the app keeps as the picture's address. Without a picture it is [item] itself, which nothing loads. */
fun ownCoverText(cover: SourceKey?, item: SourceKey): String = "${cover ?: item}$SQUARE"

/** The cover an address made by [ownCoverText] stands for, or null. */
fun ownCoverOf(address: String?): SourceKey? =
    address?.substringBefore('?')?.let(SourceKey::parse)?.takeIf { it.kind == ItemKind.Cover }

/** The song as SimpMusic's queue, database and lists know songs. */
fun SourceSong.toTrack(): Track {
    val seconds = durationMs?.let { (it + 500) / 1000 }?.toInt()
    return Track(
        album = album?.let { Album(id = albumKey?.toString().orEmpty(), name = it) },
        artists = artists.map { Artist(id = it.key?.toString().orEmpty(), name = it.name) }.ifEmpty { listOf(Artist(id = "", name = "")) },
        duration = seconds?.let(::clock),
        durationSeconds = seconds,
        isAvailable = true,
        isExplicit = false,
        likeStatus = "INDIFFERENT",
        thumbnails = listOf(Thumbnail(height = 544, url = ownCoverText(cover, key), width = 544)),
        title = title,
        videoId = key.toString(),
        videoType = null,
        category = null,
        feedbackTokens = null,
        resultType = "song",
        year = year?.toString(),
    )
}

/** A station of the source called [from], as the endless broadcast it is. */
fun SourceStation.toTrack(from: String): Track =
    SourceSong(key, name, listOf(ArtistCredit(from)), cover = cover).toTrack().copy(resultType = LIVE_RESULT_TYPE)

internal fun clock(seconds: Int): String {
    val rest = (seconds % 60).toString().padStart(2, '0')
    val minutes = seconds / 60
    return if (minutes < 60) "$minutes:$rest" else "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}:$rest"
}
