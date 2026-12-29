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
// Written for DUMusic in 2026 with code from SimpMusic.
package com.maxrave.data.fork.own

import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.common.fork.isOwnSong
import com.maxrave.data.db.datasource.LocalDataSource
import com.maxrave.common.fork.isOwnStation
import com.maxrave.domain.data.entities.DownloadState
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.entities.SongInfoEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.comments.YouTubeCommentsPage
import com.maxrave.domain.data.model.download.DownloadProgress
import com.maxrave.domain.data.model.genre.SongGenre
import com.maxrave.domain.data.model.streams.YouTubeWatchEndpoint
import com.maxrave.domain.fork.OwnMusicLink
import com.maxrave.domain.fork.OwnRadioPart
import com.maxrave.domain.fork.OwnOnDevice
import com.maxrave.domain.repository.SongRepository
import com.maxrave.domain.utils.Resource
import com.maxrave.domain.utils.YouTubeLikeStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal const val NOT_ON_YOUTUBE = "This song is your own, YouTube doesn't have it"

private const val NOTHING_SIMILAR = "Your music has nothing that goes with this song, or its server didn't answer"

private const val SONG_RADIO = "RDAMVM"

/** Whether a YouTube radio's id was made from one of the user's own songs. */
internal fun isOwnRadio(playlistId: String?): Boolean = playlistId != null && isOwnSong(playlistId.removePrefix(SONG_RADIO))

/**
 * The phone reports every finished download again at each start and at every step of another download.
 * One that is stored as downloaded is left alone, and only one that just finished is new.
 */
internal suspend fun reportDownloadState(
    downloadState: Int,
    stored: suspend () -> SongEntity?,
    write: suspend () -> Unit,
    onDownloaded: (SongEntity) -> Unit,
) {
    val row = if (downloadState == DownloadState.STATE_DOWNLOADED) stored() else null
    val wasDownloaded = row?.downloadState == DownloadState.STATE_DOWNLOADED
    if (wasDownloaded && row?.downloadedAt != null) return
    write()
    if (!wasDownloaded) row?.let(onDownloaded)
}

/**
 * Answers for the user's own songs what [youTube] would ask YouTube: from their server where it can say,
 * else that there is nothing. What only touches the database works for them as for any song.
 */
internal class OwnSongRepository(
    private val youTube: SongRepository,
    private val database: LocalDataSource,
    private val link: () -> OwnMusicLink? = ::ownMusicLink,
    /** Null where there is no own music (iOS), or before it is loaded. */
    private val onDevice: () -> OwnOnDevice? = { null },
    private val onDownloaded: (SongEntity) -> Unit = {},
) : SongRepository by youTube {
    // An own song on this device counts as downloaded; the database knows nothing of its file.
    override fun getSongById(id: String): Flow<SongEntity?> =
        if (isOwnSong(id)) youTube.getSongById(id).map { withFile(id, it) } else youTube.getSongById(id)

    override fun getSongAsFlow(id: String): Flow<SongEntity?> {
        val device = onDevice().takeIf { isOwnSong(id) } ?: return youTube.getSongAsFlow(id)
        return combine(youTube.getSongAsFlow(id), device.changes) { stored, _ -> withFile(id, stored) }.distinctUntilChanged()
    }

    override fun getDownloadedSongs(): Flow<List<SongEntity>?> {
        val device = onDevice() ?: return youTube.getDownloadedSongs()
        return youTube.getDownloadedSongs().map { downloaded -> downloaded.orEmpty() + device.kept.first() }
    }

    override suspend fun updateDownloadState(
        videoId: String,
        downloadState: Int,
    ) {
        if (isOwnSong(videoId)) return
        reportDownloadState(
            downloadState,
            stored = { youTube.getSongById(videoId).first() },
            write = { youTube.updateDownloadState(videoId, downloadState) },
            onDownloaded = onDownloaded,
        )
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
        if (isOwnRadio(playlistId) || isOwnSong(continuation)) {
            flow {
                val part = link()?.moreRadio(playlistId.removePrefix(SONG_RADIO), continuation)
                emit(part?.tracks?.let(::ArrayList) to part?.next)
            }
        } else {
            youTube.getContinueTrack(playlistId, continuation, fromPlaylist)
        }

    override fun getSongInfo(videoId: String): Flow<SongInfoEntity?> = if (isOwnSong(videoId)) flowOf(null) else youTube.getSongInfo(videoId)

    override suspend fun updateLikeStatus(
        videoId: String,
        likeStatus: Int,
    ) {
        youTube.updateLikeStatus(videoId, likeStatus)
        if (isOwnSong(videoId) && !isOwnStation(videoId)) link()?.setHeart(videoId, likeStatus == 1)
    }

    /** SimpMusic asks this for every song it starts, so it is also when an own song's heart is brought up to date. */
    override suspend fun getLikeStatus(videoId: String): Flow<YouTubeLikeStatus> =
        if (isOwnSong(videoId)) {
            flow {
                emit(YouTubeLikeStatus.INDIFFERENT)
                if (!isOwnStation(videoId)) takeOverHeart(videoId)
            }
        } else {
            youTube.getLikeStatus(videoId)
        }

    private suspend fun takeOverHeart(videoId: String) {
        val liked = link()?.heart(videoId) ?: return
        // A song played for the first time gets its row while this runs.
        val row = withTimeoutOrNull(ROW_WAIT) { youTube.getSongAsFlow(videoId).filterNotNull().first() } ?: return
        if (row.liked != liked) database.updateLiked(if (liked) 1 else 0, videoId)
    }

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
        if (isOwnSong(videoId)) radio { it.playOn(videoId) } else youTube.getRelatedData(videoId)

    override fun getComments(videoId: String): Flow<Resource<YouTubeCommentsPage?>> =
        if (isOwnSong(videoId)) flowOf(Resource.Error(NOT_ON_YOUTUBE)) else youTube.getComments(videoId)

    override fun getRadioFromEndpoint(endpoint: YouTubeWatchEndpoint): Flow<Resource<Pair<List<Track>, String?>>> =
        if (isOwnSong(endpoint.videoId) || isOwnRadio(endpoint.playlistId)) {
            val seed = endpoint.videoId?.takeIf(::isOwnSong) ?: endpoint.playlistId.orEmpty().removePrefix(SONG_RADIO)
            radio { it.startRadio(seed) }
        } else {
            youTube.getRadioFromEndpoint(endpoint)
        }

    private fun radio(ask: suspend (OwnMusicLink) -> OwnRadioPart?): Flow<Resource<Pair<List<Track>, String?>>> =
        flow {
            val part = link()?.let { ask(it) }
            emit(if (part == null) Resource.Error(NOTHING_SIMILAR) else Resource.Success(part.tracks to part.next))
        }

    private companion object {
        /** No HTTP status, so no caller takes it for a yes from YouTube. */
        const val NOTHING_SENT = 0
        val ROW_WAIT = 10.seconds
    }
}
