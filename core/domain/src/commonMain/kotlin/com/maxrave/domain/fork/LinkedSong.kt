/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.repository.StreamRepository
import com.maxrave.domain.utils.MusicVideoType
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull

private const val ANSWER_MS = 3_000L

/** A song an older link saved has YouTube's wide picture, so a link to it asks for it again. Null when [stored] is good as it is. */
suspend fun StreamRepository.freshForLink(stored: SongEntity): Track? {
    if (stored.thumbnails?.contains("ytimg.com") != true || MusicVideoType.isVideoSong(stored.videoType)) return null
    return withTimeoutOrNull(ANSWER_MS) { getFullMetadata(stored.videoId).firstOrNull()?.data }
}
