/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork.own

import com.maxrave.common.fork.isOwnSong
import com.maxrave.domain.data.entities.NewFormatEntity
import com.maxrave.domain.fork.OwnLoudness
import com.maxrave.domain.mediaservice.player.MediaPlayerInterface
import com.maxrave.domain.repository.StreamRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** What "Normalize volume" reads a song's loudness from. An own song has no row of YouTube's, so it gets one that says nothing else. */
internal suspend fun StreamRepository.levelOf(
    id: String,
    own: OwnLoudness?,
): Flow<NewFormatEntity?> = if (isOwnSong(id)) flow { emit(own?.loudnessDb(id)?.let { rowOf(id, it) }) } else getFormatFlow(id)

/** Asks for the level of the song after this one, so that its server has answered by the time it begins. */
internal suspend fun OwnLoudness?.prepareNext(player: MediaPlayerInterface) {
    val next = player.currentMediaItemIndex + 1
    val id = (if (next < player.mediaItemCount) player.getMediaItemAt(next) else null)?.mediaId ?: return
    if (isOwnSong(id)) this?.loudnessDb(id)
}

private fun rowOf(
    id: String,
    loudnessDb: Float,
) = NewFormatEntity(
    videoId = id,
    itag = 0,
    mimeType = null,
    codecs = null,
    bitrate = null,
    sampleRate = null,
    contentLength = null,
    loudnessDb = loudnessDb,
    lengthSeconds = null,
    playbackTrackingVideostatsPlaybackUrl = null,
    playbackTrackingAtrUrl = null,
    playbackTrackingVideostatsWatchtimeUrl = null,
    cpn = null,
)
