/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.own

import com.maxrave.domain.fork.StationTitles
import com.maxrave.domain.mediaservice.handler.NowPlayingTrackState

/** While an internet radio station plays: the song it says it plays, with the station in the artist's place. */
fun NowPlayingTrackState.withStationTitle(): NowPlayingTrackState {
    val station = songEntity ?: return this
    val title = StationTitles.of(station.videoId) ?: return this
    return copy(songEntity = station.copy(title = title, artistName = listOf(station.title)))
}
