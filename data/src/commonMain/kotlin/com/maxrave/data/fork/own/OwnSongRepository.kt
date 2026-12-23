package com.maxrave.data.fork.own

import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.common.fork.isOwnSong
import com.maxrave.common.fork.isOwnStation
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.entities.SongInfoEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.comments.YouTubeCommentsPage
import com.maxrave.domain.data.model.download.DownloadProgress
import com.maxrave.domain.data.model.genre.SongGenre
import com.maxrave.domain.data.model.streams.YouTubeWatchEndpoint
import com.maxrave.domain.fork.OwnOnDevice
import com.maxrave.domain.repository.SongRepository
import com.maxrave.domain.utils.Resource
import com.maxrave.domain.utils.YouTubeLikeStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

internal const val NOT_ON_YOUTUBE = "This song is your own, YouTube doesn't have it"

private const val SONG_RADIO = "RDAMVM"

/** Whether a YouTube radio's id was made from one of the user's own songs. */
internal fun isOwnRadio(playlistId: String?): Boolean = playlistId != null && isOwnSong(playlistId.removePrefix(SONG_RADIO))

/**
 * Answers for the user's own songs what [youTube] would ask YouTube: that there is nothing. What only
 * touches the database works for them as for any song.
 */
internal class OwnSongRepository(
    private val youTube: SongRepository,
    /** Null where there is no own music (iOS), or before it is loaded. */
    private val onDevice: () -> OwnOnDevice? = { null },
) : SongRepository by youTube {
    // An own song on this device counts as downloaded; the database knows nothing of its file.
    override fun getSongById(id: String): Flow<SongEntity?> =
        if (isOwnSong(id)) youTube.getSongById(id).map { withFile(id, it) } else youTube.getSongById(id)

    override fun getSongAsFlow(id: String): Flow<SongEntity?> {
        val device = onDevice().takeIf { isOwnSong(id) } ?: return youTube.getSongAsFlow(id)
        return combine(youTube.getSongAsFlow(id), device.kept) { stored, _ -> withFile(id, stored) }.distinctUntilChanged()
    }

    override fun getDownloadedSongs(): Flow<List<SongEntity>?> {
        val device = onDevice() ?: return youTube.getDownloadedSongs()
        return youTube.getDownloadedSongs().map { downloaded -> downloaded.orEmpty() + device.kept.first() }
    }

    override suspend fun updateDownloadState(
        videoId: String,
        downloadState: Int,
    ) {
        if (!isOwnSong(videoId)) youTube.updateDownloadState(videoId, downloadState)
    }

    override suspend fun updateListenCount(videoId: String) {
        if (!isOwnStation(videoId)) youTube.updateListenCount(videoId)
    }

    private suspend fun withFile(
        id: String,
        stored: SongEntity?,
    ): SongEntity? {
        val here = onDevice()?.find(id.removePrefix(MERGING_DATA_TYPE.VIDEO)) ?: return stored
        return stored?.copy(downloadState = here.downloadState) ?: here
    }

    override fun requestGenres(
        videoId: String,
        stored: List<SongGenre>?,
    ) {
        if (!isOwnSong(videoId)) youTube.requestGenres(videoId, stored)
    }

    // True: "asked, and there is none", so nothing asks again.
    override suspend fun lookUpGenres(videoId: String): Boolean = isOwnSong(videoId) || youTube.lookUpGenres(videoId)

    override fun contributeAudioAnalysis(videoId: String) {
        if (!isOwnSong(videoId)) youTube.contributeAudioAnalysis(videoId)
    }

    override fun getContinueTrack(
        playlistId: String,
        continuation: String,
        fromPlaylist: Boolean,
    ): Flow<Pair<ArrayList<Track>?, String?>> =
        if (isOwnRadio(playlistId)) flowOf(null to null) else youTube.getContinueTrack(playlistId, continuation, fromPlaylist)

    override fun getSongInfo(videoId: String): Flow<SongInfoEntity?> = if (isOwnSong(videoId)) flowOf(null) else youTube.getSongInfo(videoId)

    override suspend fun getLikeStatus(videoId: String): Flow<YouTubeLikeStatus> =
        if (isOwnSong(videoId)) flowOf(YouTubeLikeStatus.INDIFFERENT) else youTube.getLikeStatus(videoId)

    override suspend fun addToYouTubeLiked(mediaId: String?): Flow<Int> =
        if (isOwnSong(mediaId)) flowOf(NOTHING_SENT) else youTube.addToYouTubeLiked(mediaId)

    override suspend fun addToYouTubeDisliked(mediaId: String?): Flow<Int> =
        if (isOwnSong(mediaId)) flowOf(NOTHING_SENT) else youTube.addToYouTubeDisliked(mediaId)

    override suspend fun removeFromYouTubeLiked(mediaId: String?): Flow<Int> =
        if (isOwnSong(mediaId)) flowOf(NOTHING_SENT) else youTube.removeFromYouTubeLiked(mediaId)

    override fun downloadToFile(
        track: Track,
        path: String,
        videoId: String,
        isVideo: Boolean,
    ): Flow<DownloadProgress> =
        if (isOwnSong(videoId)) flowOf(DownloadProgress.failed(NOT_ON_YOUTUBE)) else youTube.downloadToFile(track, path, videoId, isVideo)

    override fun getRelatedData(videoId: String): Flow<Resource<Pair<List<Track>, String?>>> =
        if (isOwnSong(videoId)) flowOf(Resource.Error(NOT_ON_YOUTUBE)) else youTube.getRelatedData(videoId)

    override fun getComments(videoId: String): Flow<Resource<YouTubeCommentsPage?>> =
        if (isOwnSong(videoId)) flowOf(Resource.Error(NOT_ON_YOUTUBE)) else youTube.getComments(videoId)

    override fun getRadioFromEndpoint(endpoint: YouTubeWatchEndpoint): Flow<Resource<Pair<List<Track>, String?>>> =
        if (isOwnSong(endpoint.videoId) || isOwnRadio(endpoint.playlistId)) {
            flowOf(Resource.Error(NOT_ON_YOUTUBE))
        } else {
            youTube.getRadioFromEndpoint(endpoint)
        }

    private companion object {
        /** No HTTP status, so no caller takes it for a yes from YouTube. */
        const val NOTHING_SENT = 0
    }
}
