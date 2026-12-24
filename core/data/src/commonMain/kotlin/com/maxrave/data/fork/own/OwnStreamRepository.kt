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
