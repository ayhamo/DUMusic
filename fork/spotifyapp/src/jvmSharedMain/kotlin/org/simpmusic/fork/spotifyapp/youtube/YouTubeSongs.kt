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
