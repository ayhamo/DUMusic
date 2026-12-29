/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

data class OpenedListState(
    val rows: List<SpotifyRow> = emptyList(),
    /** More rows or more of their songs are on the way. */
    val working: Boolean = true,
    /** What ended the loading early. The rows until then stay. */
    val trouble: SpotifyTrouble.Kind? = null,
    /** False when a public link shows only the beginning of the list. */
    val complete: Boolean = true,
) {
    val playable: Int get() = rows.count { it.track != null }

    /** What a queue of the list holds: each song once, because two Spotify releases can lead to one YouTube song. */
    fun tracks(): List<Track> = rows.mapNotNull { it.track }.distinctBy { it.videoId }
}

/** A list on a page of its own: the Spotify playlist [id], or the songs of a public link when [isLink]. [before] stays until songs come. */
class OpenedList(
    val id: String,
    private val isLink: Boolean,
    private val lists: SpotifyLists,
    private val links: MusicLinks,
    before: List<SpotifyRow> = emptyList(),
) {
    private val _state = MutableStateFlow(OpenedListState(before))
    val state: StateFlow<OpenedListState> = _state

    /** What the user corrected during this load, by song key. The rows still to come were made without it. */
    private val corrections = MutableStateFlow(emptyMap<String, Track?>())

    /** Returns when every song was looked up, or after a trouble. */
    suspend fun load() {
        corrections.value = emptyMap() // saved by now, so the new rows have them
        _state.update { it.copy(working = true, trouble = null) }
        try {
            rows().collect { songs -> _state.update { it.copy(rows = songs.rows.withCorrections(), complete = songs.complete) } }
            _state.update { it.copy(working = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(working = false, trouble = e.trouble) }
        }
    }

    private fun rows(): Flow<LinkedSongs> {
        if (!isLink) return lists.open(id).map { LinkedSongs(it, complete = true) }
        val link = readMusicLink(id) ?: return flowOf(LinkedSongs(emptyList(), complete = true))
        return links.songs(link)
    }

    /** The user picked [track] for the song [key], or said YouTube Music doesn't have it. */
    fun corrected(key: String, track: Track?) {
        corrections.update { it + (key to track) } // first, so that rows arriving right now have it too
        _state.update { state -> state.copy(rows = state.rows.map { if (it.key == key) it.correctedTo(track) else it }) }
    }

    private fun List<SpotifyRow>.withCorrections(): List<SpotifyRow> {
        val made = corrections.value
        if (made.isEmpty()) return this
        return map { row ->
            val key = row.key
            if (key != null && key in made) row.correctedTo(made[key]) else row
        }
    }

    private fun SpotifyRow.correctedTo(track: Track?) = copy(track = track, found = if (track == null) Found.Missing else Found.Sure)
}

/** The row as SimpMusic's song rows draw it: Spotify's name and picture, and the id of the song that plays. */
fun SpotifyRow.shown() = Track(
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
