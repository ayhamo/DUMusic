/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.own

import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.common.fork.isOwnSong
import com.simpmusic.media_jvm.mpv.StreamRelay
import org.koin.core.context.GlobalContext
import org.simpmusic.fork.ownmusic.OwnStreams
import org.simpmusic.fork.ownmusic.ownCoverOf
import org.simpmusic.fork.ownmusic.play.LoadAhead
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.media.MediaLocation
import java.io.File
import java.net.URI

/**
 * What mpv opens for one of the user's own songs, or null when its source doesn't have it now. Without [playsNow] it is
 * for what reads a song and doesn't play it: that waits for one that is being loaded ahead, and never ends that.
 */
internal suspend fun ownSongAddress(id: String, playsNow: Boolean = true): String? =
    try {
        if (!playsNow) GlobalContext.get().get<LoadAhead>().awaitRunning(id.removePrefix(MERGING_DATA_TYPE.VIDEO))
        when (val location = GlobalContext.get().get<OwnStreams>().locate(id, playsNow)) {
            is MediaLocation.Local -> File(URI(location.uri)).path
            else -> StreamRelay.ownLink(id)
        }
    } catch (_: SourceException) {
        null // the reason is kept in OwnSongFailures
    }

/** Waits until own song [id] is here whole, when the user wants the next songs loaded early. Nothing for other songs. */
internal suspend fun loadOwnSongAhead(id: String) {
    if (isOwnSong(id)) GlobalContext.get().get<LoadAhead>().prepare(id)
}

/** [thumbnail] for programs outside the app: they can't open an own cover's address, so they get one they can. */
fun openableCover(thumbnail: String?): String? = ownCoverOf(thumbnail)?.let { StreamRelay.ownLink(it.toString()) } ?: thumbnail
