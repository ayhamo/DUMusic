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
package org.simpmusic.fork.ownmusic

import com.maxrave.common.Config
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.mediaservice.handler.PlaylistType
import com.maxrave.domain.mediaservice.handler.QueueData
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey

/** A queue of the user's own music as SimpMusic's player takes it: it begins with number [first]. */
class OwnQueue(val data: QueueData.Data, val first: Int, val click: String)

/** [from] is the page the songs are on, if any. Null when there is no song number [first]. */
fun ownQueue(
    tracks: List<Track>,
    first: Int,
    name: String,
    from: SourceKey? = null,
): OwnQueue? {
    val track = tracks.getOrNull(first) ?: return null
    // An album in its own order plays without crossfade, as YouTube's do.
    val asAlbum = from?.kind == ItemKind.Album
    return OwnQueue(
        QueueData.Data(
            listTracks = ArrayList(tracks),
            firstPlayedTrack = track,
            playlistId = from?.toString(),
            playlistName = name,
            playlistType = if (asAlbum) PlaylistType.ALBUM else PlaylistType.PLAYLIST,
            continuation = null,
        ),
        first,
        if (asAlbum) Config.ALBUM_CLICK else Config.PLAYLIST_CLICK,
    )
}

/** A radio that goes on by itself: its queue is known by its first song, as [OwnMixes] knows it. */
fun MixPart.toQueue(name: String): OwnQueue? {
    val tracks = songs.map { it.toTrack() }
    val first = tracks.firstOrNull() ?: return null
    return OwnQueue(
        QueueData.Data(
            listTracks = ArrayList(tracks),
            firstPlayedTrack = first,
            playlistId = "RDAMVM${first.videoId}",
            playlistName = name,
            playlistType = PlaylistType.RADIO,
            continuation = next.toString(),
        ),
        0,
        Config.PLAYLIST_CLICK,
    )
}
