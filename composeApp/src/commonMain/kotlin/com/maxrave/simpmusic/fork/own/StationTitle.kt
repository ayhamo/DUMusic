package com.maxrave.simpmusic.fork.own

import com.maxrave.domain.fork.StationTitles
import com.maxrave.domain.mediaservice.handler.NowPlayingTrackState

/** While an internet radio station plays: the song it says it plays, with the station in the artist's place. */
fun NowPlayingTrackState.withStationTitle(): NowPlayingTrackState {
    val station = songEntity ?: return this
    val title = StationTitles.of(station.videoId) ?: return this
    return copy(songEntity = station.copy(title = title, artistName = listOf(station.title)))
}
