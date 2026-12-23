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
package com.maxrave.simpmusic.fork.own

import com.maxrave.common.Config
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.mediaservice.handler.PlaylistType
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import org.simpmusic.fork.ownmusic.OwnMixes
import org.simpmusic.fork.ownmusic.MixPart
import org.simpmusic.fork.ownmusic.toTrack
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong

/** Plays [songs] as the queue, beginning with number [first]. [from] is the page they are on, if any. */
internal fun BaseViewModel.playOwn(
    songs: List<SourceSong>,
    first: Int,
    name: String,
    from: SourceKey? = null,
) {
    playOwnTracks(songs.map { it.toTrack() }, first, name, from)
}

internal fun BaseViewModel.playOwnTracks(
    tracks: List<Track>,
    first: Int,
    name: String,
    from: SourceKey? = null,
) {
    val track = tracks.getOrNull(first) ?: return
    // An album in its own order plays without crossfade, as YouTube's do.
    val asAlbum = from?.kind == ItemKind.Album
    setQueueData(
        QueueData.Data(
            listTracks = ArrayList(tracks),
            firstPlayedTrack = track,
            playlistId = from?.toString(),
            playlistName = name,
            playlistType = if (asAlbum) PlaylistType.ALBUM else PlaylistType.PLAYLIST,
            continuation = null,
        ),
    )
    loadMediaItem(track, if (asAlbum) Config.ALBUM_CLICK else Config.PLAYLIST_CLICK, first)
}

/** Plays a radio that goes on by itself: its queue is known by its first song, as [OwnMixes] knows it. */
internal fun BaseViewModel.playRadio(
    part: MixPart,
    name: String,
) {
    val tracks = part.songs.map { it.toTrack() }
    val first = tracks.firstOrNull() ?: return
    setQueueData(
        QueueData.Data(
            listTracks = ArrayList(tracks),
            firstPlayedTrack = first,
            playlistId = "RDAMVM${first.videoId}",
            playlistName = name,
            playlistType = PlaylistType.RADIO,
            continuation = part.next.toString(),
        ),
    )
    loadMediaItem(first, Config.PLAYLIST_CLICK, 0)
}
