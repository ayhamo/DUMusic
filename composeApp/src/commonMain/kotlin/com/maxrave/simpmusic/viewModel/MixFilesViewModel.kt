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
package com.maxrave.simpmusic.viewModel

import androidx.lifecycle.viewModelScope
import com.eygraber.uri.Uri
import com.maxrave.common.Config
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import com.maxrave.domain.fork.MixImport
import com.maxrave.domain.fork.MixLibrary
import com.maxrave.domain.fork.MixSong
import com.maxrave.domain.mediaservice.handler.PlaylistType
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.domain.repository.SongRepository
import com.maxrave.domain.utils.toTrack
import com.maxrave.simpmusic.expect.writePickedFile
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.mix_files
import simpmusic.composeapp.generated.resources.mix_files_cannot_read
import simpmusic.composeapp.generated.resources.mix_files_cannot_save
import simpmusic.composeapp.generated.resources.mix_files_none
import simpmusic.composeapp.generated.resources.mix_files_saved

/** Loads and saves the user's transitions as files, and plays an imported file's songs in order. */
class MixFilesViewModel(
    private val songs: SongRepository,
) : BaseViewModel() {
    private val shown = MutableStateFlow<Imported?>(null)

    /** The file read last. [saved]: its mixes are in place, else the user is asked about the ones it changes. */
    class Imported(val file: MixImport, val saved: Boolean)

    val imported: StateFlow<Imported?> = shown

    fun import(uri: Uri) {
        viewModelScope.launch {
            val file =
                withContext(Dispatchers.IO) {
                    runCatching { MixLibrary.instance?.read(readPickedFile(uri).decodeToString()) }.getOrNull()
                } ?: return@launch makeToast(getString(Res.string.mix_files_cannot_read))
            if (file.refused == null && file.changes.isEmpty()) save(file, replace = false) else shown.value = Imported(file, saved = false)
        }
    }

    fun save(file: MixImport, replace: Boolean) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { MixLibrary.instance?.save(file, replace) }.isSuccess }
            if (!saved) return@launch makeToast(getString(Res.string.mix_files_cannot_save))
            shown.value = Imported(file, saved = true)
        }
    }

    fun close() {
        shown.value = null
    }

    fun export(uri: Uri) {
        viewModelScope.launch {
            val done =
                withContext(Dispatchers.IO) {
                    runCatching {
                        val text = MixLibrary.instance?.export { id -> songs.getSongById(id).firstOrNull()?.let { it.title to it.artistName.orEmpty().joinToString() } }
                        text?.let { writePickedFile(uri, it) } != null
                    }
                }
            makeToast(
                getString(
                    when (done.getOrNull()) {
                        true -> Res.string.mix_files_saved
                        false -> Res.string.mix_files_none
                        null -> Res.string.mix_files_cannot_save
                    },
                ),
            )
        }
    }

    fun play(file: MixImport) {
        viewModelScope.launch {
            val tracks = withContext(Dispatchers.IO) { file.songs.map { songs.getSongById(it.videoId).firstOrNull()?.toTrack() ?: it.toTrack() } }
            val first = tracks.firstOrNull() ?: return@launch
            setQueueData(
                QueueData.Data(
                    listTracks = tracks,
                    firstPlayedTrack = first,
                    playlistId = null,
                    playlistName = file.name ?: getString(Res.string.mix_files),
                    playlistType = PlaylistType.PLAYLIST,
                    continuation = null,
                ),
            )
            loadMediaItem(first, Config.PLAYLIST_CLICK, 0)
        }
    }

    private fun MixSong.toTrack() =
        Track(
            album = null,
            artists = artist?.let { listOf(Artist(null, it)) },
            duration = null,
            durationSeconds = null,
            isAvailable = true,
            isExplicit = false,
            likeStatus = null,
            thumbnails = listOf(Thumbnail(360, "https://i.ytimg.com/vi/$videoId/hqdefault.jpg", 480)),
            title = title ?: videoId,
            videoId = videoId,
            videoType = null,
            category = null,
            feedbackTokens = null,
            resultType = null,
        )
}
