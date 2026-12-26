/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.mediaservice.handler.NowPlayingTrackState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine

/** What an internet radio station says it plays right now. */
data class StationTitle(
    val stationId: String,
    val title: String,
)

object StationTitles {
    private val latest = MutableStateFlow<StationTitle?>(null)

    val now: StateFlow<StationTitle?> = latest.asStateFlow()

    fun of(stationId: String?): String? = latest.value?.takeIf { it.stationId == stationId }?.title

    /** A blank [title] means that the station stopped saying. */
    fun tell(
        stationId: String,
        title: String,
    ) {
        latest.value = title.trim().takeIf { it.isNotEmpty() }?.let { StationTitle(stationId, it) }
    }
}

/** While an internet radio station plays: the song it says it plays, with the station in the artist's place. */
fun NowPlayingTrackState.withStationTitle(): NowPlayingTrackState {
    val station = songEntity ?: return this
    val title = StationTitles.of(station.videoId) ?: return this
    return copy(songEntity = station.copy(title = title, artistName = listOf(station.title)))
}

/** The same, again each time the station says another. */
fun Flow<NowPlayingTrackState>.withStationTitles(): Flow<NowPlayingTrackState> = combine(StationTitles.now) { state, _ -> state.withStationTitle() }
