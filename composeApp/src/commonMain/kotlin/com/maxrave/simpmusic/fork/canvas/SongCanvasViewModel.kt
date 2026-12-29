/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.canvas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.fork.canvas.BestParts
import com.maxrave.fork.canvas.CanvasSource
import com.maxrave.fork.canvas.PlayingCanvas
import com.maxrave.fork.canvas.ShownCanvas
import com.maxrave.fork.canvas.SongCanvas
import com.maxrave.fork.canvas.SongChoice
import com.maxrave.fork.canvas.VideoHit
import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** "Pick another video": the search's answer, and the video being tried. */
sealed interface VideoList {
    data object Closed : VideoList

    data object Loading : VideoList

    data object Failed : VideoList

    data class Ready(
        val videos: List<VideoHit>,
        val trying: String? = null,
        /** Videos that were tried and make no loop. */
        val useless: Set<String> = emptySet(),
    ) : VideoList
}

/** The canvas and best part choices of the song that is playing. */
class SongCanvasViewModel(
    private val canvas: SongCanvas,
    private val bestParts: BestParts,
    private val playing: PlayingCanvas,
) : ViewModel() {
    val shown = canvas.shown
    val part = bestParts.part

    private val _choice = MutableStateFlow(SongChoice())
    val choice: StateFlow<SongChoice> = _choice.asStateFlow()

    private val _sourcesOn = MutableStateFlow<Set<CanvasSource>>(emptySet())
    val sourcesOn: StateFlow<Set<CanvasSource>> = _sourcesOn.asStateFlow()

    private val _videos = MutableStateFlow<VideoList>(VideoList.Closed)
    val videos: StateFlow<VideoList> = _videos.asStateFlow()

    private var videosJob: Job? = null

    val positionMs: Long get() = playing.positionMs

    fun load(songId: String) {
        videosJob?.cancel()
        _videos.value = VideoList.Closed
        viewModelScope.launch {
            _sourcesOn.value = canvas.settings.sourcesOn()
            _choice.value = canvas.settings.choice(songId)
        }
    }

    fun switchSource(
        songId: String,
        source: CanvasSource,
        on: Boolean,
    ) = change(songId) { it.switched(source, on) }

    fun reset(songId: String) = change(songId) { SongChoice() }

    fun pickPart(startMs: Long) = withShown { canvas.pickPart(it, startMs) }

    fun rejectVideo() = withShown { canvas.reject(it) }

    fun findVideos() {
        val song = playing.song ?: return
        videosJob?.cancel()
        _videos.value = VideoList.Loading
        videosJob =
            viewModelScope.launch {
                _videos.value =
                    trying { VideoList.Ready(canvas.videos(song, playing.durationSeconds)) } ?: VideoList.Failed
            }
    }

    fun pickVideo(videoId: String) {
        val song = playing.song ?: return
        val list = _videos.value as? VideoList.Ready ?: return
        if (list.trying != null) return
        _videos.value = list.copy(trying = videoId)
        videosJob =
            viewModelScope.launch {
                when (trying { canvas.pickVideo(song, playing.durationSeconds, videoId) }) {
                    true -> {
                        reload(song)
                        _videos.value = VideoList.Closed
                    }

                    false -> updateList { it.copy(trying = null, useless = it.useless + videoId) }

                    null -> _videos.value = VideoList.Failed
                }
            }
    }

    fun savePart(
        songId: String,
        startMs: Long,
    ) {
        viewModelScope.launch { bestParts.setOwn(songId, startMs) }
    }

    fun forgetPart(songId: String) {
        viewModelScope.launch {
            bestParts.forgetOwn(songId)
            playing.findBestPart()
        }
    }

    private fun change(
        songId: String,
        change: (SongChoice) -> SongChoice,
    ) {
        viewModelScope.launch {
            canvas.change(songId, change)
            _choice.value = canvas.settings.choice(songId)
        }
    }

    private fun withShown(act: suspend (ShownCanvas) -> Unit) {
        val now = shown.value ?: return
        viewModelScope.launch {
            act(now)
            _choice.value = canvas.settings.choice(now.songId)
        }
    }

    private suspend fun reload(song: SongEntity) {
        _choice.value = canvas.settings.choice(song.videoId)
    }

    private fun updateList(change: (VideoList.Ready) -> VideoList.Ready) = _videos.update { if (it is VideoList.Ready) change(it) else it }

    /** Null when the request failed. */
    private suspend fun <T> trying(ask: suspend () -> T): T? =
        try {
            ask()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w("SongCanvas", "videos: ${e.message}")
            null
        }
}
