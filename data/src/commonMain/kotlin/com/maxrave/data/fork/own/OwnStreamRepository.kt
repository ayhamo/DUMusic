package com.maxrave.data.fork.own

import com.maxrave.common.fork.isOwnSong
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.mediaService.SponsorSkipSegments
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.CastStream
import com.maxrave.domain.repository.StreamRepository
import com.maxrave.domain.utils.Resource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Never asks [youTube] or SponsorBlock about the user's own songs: the players open those by themselves. */
internal class OwnStreamRepository(
    private val youTube: StreamRepository,
) : StreamRepository by youTube {
    override suspend fun updateFormat(videoId: String) {
        if (!isOwnSong(videoId)) youTube.updateFormat(videoId)
    }

    override fun getStream(
        dataStoreManager: DataStoreManager,
        videoId: String,
        isDownloading: Boolean,
        isVideo: Boolean,
        muxed: Boolean,
        audioMimeType: String?,
        keepItag: Int?,
    ): Flow<String?> =
        if (isOwnSong(videoId)) {
            flowOf(null)
        } else {
            youTube.getStream(dataStoreManager, videoId, isDownloading, isVideo, muxed, audioMimeType, keepItag)
        }

    override fun getSkipSegments(videoId: String): Flow<Resource<List<SponsorSkipSegments>>> =
        if (isOwnSong(videoId)) flowOf(Resource.Success(emptyList())) else youTube.getSkipSegments(videoId)

    override fun getFullMetadata(videoId: String): Flow<Resource<Track>> =
        if (isOwnSong(videoId)) flowOf(Resource.Error(NOT_ON_YOUTUBE)) else youTube.getFullMetadata(videoId)

    override suspend fun getCastStream(
        videoId: String,
        itag: Int?,
        preferredAudioLanguage: String?,
    ): CastStream? = if (isOwnSong(videoId)) null else youTube.getCastStream(videoId, itag, preferredAudioLanguage)
}
