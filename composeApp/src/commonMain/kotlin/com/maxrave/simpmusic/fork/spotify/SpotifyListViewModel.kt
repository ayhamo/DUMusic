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
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import com.maxrave.domain.mediaservice.handler.PlaylistType
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.simpmusic.fork.spotifyapp.Found
import org.simpmusic.fork.spotifyapp.LinkedSongs
import org.simpmusic.fork.spotifyapp.MusicLinks
import org.simpmusic.fork.spotifyapp.SpotifyLists
import org.simpmusic.fork.spotifyapp.SpotifyRow
import org.simpmusic.fork.spotifyapp.SpotifyTrouble
import org.simpmusic.fork.spotifyapp.readMusicLink

internal data class SpotifyListState(
    val rows: List<SpotifyRow> = emptyList(),
    /** More rows or more of their songs are on the way. */
    val working: Boolean = true,
    /** What ended the loading early. The rows until then stay. */
    val trouble: SpotifyTrouble.Kind? = null,
    /** False when a public link shows only the beginning of the list. */
    val complete: Boolean = true,
) {
    val playable: Int get() = rows.count { it.track != null }
}

class SpotifyListViewModel(
    private val list: SpotifyListDestination,
    private val lists: SpotifyLists,
    private val links: MusicLinks,
) : BaseViewModel() {
    private val _state = MutableStateFlow(SpotifyListState())
    internal val state: StateFlow<SpotifyListState> = _state
    private var loading: Job? = null

    init {
        load()
    }

    fun load() {
        loading?.cancel()
        _state.update { it.copy(working = true, trouble = null) }
        loading =
            viewModelScope.launch {
                try {
                    rows().collect { songs -> _state.update { it.copy(rows = songs.rows, complete = songs.complete) } }
                    _state.update { it.copy(working = false) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _state.update { it.copy(working = false, trouble = (e as? SpotifyTrouble)?.kind ?: SpotifyTrouble.Kind.Other) }
                }
            }
    }

    private fun rows(): Flow<LinkedSongs> {
        if (!list.isLink) return lists.open(list.id).map { LinkedSongs(it, complete = true) }
        val link = readMusicLink(list.id) ?: return flowOf(LinkedSongs(emptyList(), complete = true))
        return links.songs(link)
    }

    /** Plays the found songs, from [row] on. */
    fun play(row: SpotifyRow? = null) = play(tracks(), row?.track?.videoId)

    fun shuffle() = play(tracks().shuffled(), null)

    // A queue holds each song once: two Spotify releases can lead to one YouTube song.
    private fun tracks(): List<Track> = _state.value.rows.mapNotNull { it.track }.distinctBy { it.videoId }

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
    ) = _state.update { state ->
        state.copy(rows = state.rows.map { if (it.key == key) it.copy(track = track, found = if (track == null) Found.Missing else Found.Sure) else it })
    }
}

/** The row as SimpMusic's song rows draw it: Spotify's name and picture, and the id of the song that plays. */
internal fun SpotifyRow.shown() =
    Track(
        album = track?.album,
        artists = listOf(Artist(null, artists)),
        duration = track?.duration,
        durationSeconds = track?.durationSeconds,
        isAvailable = track != null,
        isExplicit = track?.isExplicit ?: false,
        likeStatus = null,
        thumbnails = (imageUrl ?: track?.thumbnails?.lastOrNull()?.url)?.let { listOf(Thumbnail(300, it, 300)) },
        title = title,
        videoId = track?.videoId.orEmpty(),
        videoType = null,
        category = null,
        feedbackTokens = null,
        resultType = null,
    )
