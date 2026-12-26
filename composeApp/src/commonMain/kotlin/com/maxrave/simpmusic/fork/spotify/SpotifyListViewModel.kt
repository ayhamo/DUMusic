/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.spotify

import androidx.lifecycle.viewModelScope
import com.maxrave.common.Config
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.mediaservice.handler.PlaylistType
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.simpmusic.fork.spotifyapp.MusicLinks
import org.simpmusic.fork.spotifyapp.OpenedList
import org.simpmusic.fork.spotifyapp.OpenedListState
import org.simpmusic.fork.spotifyapp.SpotifyLists
import org.simpmusic.fork.spotifyapp.SpotifyRow

class SpotifyListViewModel(
    private val list: SpotifyListDestination,
    lists: SpotifyLists,
    links: MusicLinks,
) : BaseViewModel() {
    private val opened = OpenedList(list.id, list.isLink, lists, links)
    val state: StateFlow<OpenedListState> = opened.state
    private var loading: Job? = null

    init {
        load()
    }

    fun load() {
        loading?.cancel()
        loading = viewModelScope.launch { opened.load() }
    }

    /** Plays the found songs, from [row] on. */
    fun play(row: SpotifyRow? = null) = play(state.value.tracks(), row?.track?.videoId)

    fun shuffle() = play(state.value.tracks().shuffled(), null)

    private fun play(
        tracks: List<Track>,
        startId: String?,
    ) {
        val index = tracks.indexOfFirst { it.videoId == startId }.coerceAtLeast(0)
        val first = tracks.getOrNull(index) ?: return
        setQueueData(
            QueueData.Data(
                listTracks = ArrayList(tracks),
                firstPlayedTrack = first,
                playlistId = null,
                playlistName = list.name,
                playlistType = PlaylistType.PLAYLIST,
                continuation = null,
            ),
        )
        loadMediaItem(first, Config.PLAYLIST_CLICK, index)
    }

    /** The user picked [track] for the song [key], or said YouTube Music doesn't have it. */
    fun corrected(
        key: String,
        track: Track?,
    ) = opened.corrected(key, track)
}
