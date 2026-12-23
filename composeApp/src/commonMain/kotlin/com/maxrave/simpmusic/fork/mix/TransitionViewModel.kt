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
package com.maxrave.simpmusic.fork.mix

import androidx.lifecycle.viewModelScope
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionPicture
import com.maxrave.domain.fork.TransitionStudio
import com.maxrave.domain.mediaservice.handler.PlayerEvent
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.transition_limit
import simpmusic.composeapp.generated.resources.transition_preview_failed

/** The transitions between the playing song and the ones after it, one pair at a time. */
class TransitionViewModel : BaseViewModel() {
    /** [picture] is null while one of the songs isn't analysed. */
    class Shown(val from: Track, val to: Track, val picture: TransitionPicture?, val first: Boolean, val last: Boolean) {
        val pair get() = SongPair(from.videoId, to.videoId)
    }

    /** [at]: seconds from the mix's start; null while it is being prepared. */
    class Preview(val at: Double?)

    private val studio = TransitionStudio.instance

    /** How many songs after the playing one the pair starts. */
    private val ahead = MutableStateFlow(0)
    private val playing = MutableStateFlow<Preview?>(null)
    private var job: Job? = null

    val preview: StateFlow<Preview?> = playing

    /** Null: nothing comes next. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val shown: StateFlow<Shown?> =
        combine(mediaPlayerHandler.queueData, mediaPlayerHandler.nowPlaying, ahead, studio?.changes ?: flowOf(0)) { queue, _, ahead, _ ->
            queue?.data?.listTracks.orEmpty() to ahead
        }.mapLatest { (songs, ahead) ->
            val at = mediaPlayerHandler.currentOrderIndex() + ahead
            val from = songs.getOrNull(at)
            val to = songs.getOrNull(at + 1)
            if (from == null || to == null) return@mapLatest null
            Shown(from, to, studio?.look(SongPair(from.videoId, to.videoId), position()), first = ahead == 0, last = at + 2 >= songs.size)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** The first song's position; a song that isn't playing yet starts at 0. */
    private fun position() = if (ahead.value == 0) mediaPlayerHandler.getProgress().coerceAtLeast(0) / 1000.0 else 0.0

    fun step(by: Int) {
        stopPreview()
        ahead.value = (ahead.value + by).coerceAtLeast(0)
    }

    fun change(change: TransitionChange) {
        val pair = shown.value?.pair ?: return
        stopPreview()
        viewModelScope.launch { studio?.change(pair, change) }
    }

    fun move(
        outgoing: Boolean,
        bySec: Double,
        exact: Boolean,
    ) {
        val pair = shown.value?.pair ?: return
        stopPreview()
        viewModelScope.launch {
            if (studio?.move(pair, position(), outgoing, bySec, exact) == false) makeToast(getString(Res.string.transition_limit))
        }
    }

    /** The app's own playback waits while the preview plays. */
    fun startPreview() {
        val pair = shown.value?.pair ?: return
        val studio = studio ?: return
        stopPreview()
        job =
            viewModelScope.launch {
                val resume = mediaPlayerHandler.controlState.value.isPlaying
                if (resume) mediaPlayerHandler.onPlayerEvent(PlayerEvent.PlayPause)
                playing.value = Preview(null)
                try {
                    if (!studio.preview(pair) { playing.value = Preview(it) }) makeToast(getString(Res.string.transition_preview_failed))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // no room left for the songs, for one
                    makeToast(getString(Res.string.transition_preview_failed))
                } finally {
                    withContext(NonCancellable) {
                        playing.value = null
                        if (resume && !mediaPlayerHandler.controlState.value.isPlaying) mediaPlayerHandler.onPlayerEvent(PlayerEvent.PlayPause)
                    }
                }
            }
    }

    fun stopPreview() {
        job?.cancel()
        job = null
    }
}
