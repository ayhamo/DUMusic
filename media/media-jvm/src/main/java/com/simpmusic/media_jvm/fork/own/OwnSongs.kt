package com.simpmusic.media_jvm.fork.own

import com.simpmusic.media_jvm.mpv.StreamRelay
import org.koin.core.context.GlobalContext
import org.simpmusic.fork.ownmusic.OwnStreams
import org.simpmusic.fork.ownmusic.ownCoverOf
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

/** [thumbnail] for programs outside the app: they can't open an own cover's address, so they get one they can. */
fun openableCover(thumbnail: String?): String? = ownCoverOf(thumbnail)?.let { StreamRelay.ownLink(it.toString()) } ?: thumbnail
