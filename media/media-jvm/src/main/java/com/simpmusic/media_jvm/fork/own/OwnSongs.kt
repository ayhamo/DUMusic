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
package com.simpmusic.media_jvm.fork.own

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

/** What mpv opens for one of the user's own songs, or null when its source doesn't have it now. */
internal suspend fun ownSongAddress(id: String): String? =
    try {
        when (val location = GlobalContext.get().get<OwnStreams>().locate(id)) {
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
