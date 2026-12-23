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
package org.simpmusic.fork.spotifyapp.youtube

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.searchResult.songs.Album
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import com.maxrave.domain.utils.MusicVideoType
import com.maxrave.kotlinytmusicscraper.models.SongItem
import org.simpmusic.fork.spotify.model.YouTubeArtist
import org.simpmusic.fork.spotify.model.YouTubeSong

internal fun SongItem.toYouTubeSong() = YouTubeSong(
    videoId = id,
    title = title,
    artists = artists.map { YouTubeArtist(it.name, it.id?.ifEmpty { null }) },
    durationMs = (duration ?: 0) * 1000L,
    albumId = album?.id?.ifEmpty { null },
    album = album?.name?.ifEmpty { null },
    imageUrl = thumbnail.ifEmpty { null },
    explicit = explicit,
    isVideo = MusicVideoType.isVideoSong(musicVideoType),
)

internal fun YouTubeSong.toTrack() = Track(
    album = album?.let { Album(albumId.orEmpty(), it) },
    artists = artists.map { Artist(it.channelId, it.name) },
    duration = (durationMs / 1000).toString(),
    durationSeconds = (durationMs / 1000).toInt(),
    isAvailable = true,
    isExplicit = explicit,
    likeStatus = null,
    // Null and not empty: SimpMusic takes the last of a list without looking.
    thumbnails = imageUrl?.let { listOf(Thumbnail(544, it, 544)) },
    title = title,
    videoId = videoId,
    videoType = null,
    category = null,
    feedbackTokens = null,
    resultType = null,
)

internal fun Track.toYouTubeSong() = YouTubeSong(
    videoId = videoId,
    title = title,
    artists = artists.orEmpty().map { YouTubeArtist(it.name, it.id?.ifEmpty { null }) },
    durationMs = (durationSeconds ?: 0) * 1000L,
    albumId = album?.id?.ifEmpty { null },
    album = album?.name?.ifEmpty { null },
    imageUrl = thumbnails?.lastOrNull()?.url,
    explicit = isExplicit,
    isVideo = MusicVideoType.isVideoSong(videoType),
)
