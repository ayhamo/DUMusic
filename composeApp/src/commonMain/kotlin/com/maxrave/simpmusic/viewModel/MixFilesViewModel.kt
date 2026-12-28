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
// Written for DUMusic in 2026 with code from SimpMusic.
package com.maxrave.simpmusic.viewModel

import androidx.lifecycle.viewModelScope
import com.eygraber.uri.Uri
import com.maxrave.common.Config
import com.maxrave.domain.fork.MixFiles
import com.maxrave.domain.fork.MixImport
import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.mediaservice.handler.PlaylistType
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.domain.repository.SongRepository
import com.maxrave.simpmusic.expect.writePickedFile
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.mix_files
import simpmusic.composeapp.generated.resources.mix_files_cannot_read
import simpmusic.composeapp.generated.resources.mix_files_cannot_save
import simpmusic.composeapp.generated.resources.mix_files_none
import simpmusic.composeapp.generated.resources.mix_files_saved

/** Loads and saves the user's transitions as files, and plays an imported file's songs in order. */
class MixFilesViewModel(
    songs: SongRepository,
) : BaseViewModel() {
    private val files = MixFiles(songs)
    private val shown = MutableStateFlow<MixFiles.Imported?>(null)

    /** The file read last. */
    val imported: StateFlow<MixFiles.Imported?> = shown

    /** The saved mixes that [imported] changes were replaced. */
    var replaced = false
        private set

    fun import(uri: Uri) {
        viewModelScope.launch {
            val read = files.import { readPickedFile(uri).decodeToString() } ?: return@launch makeToast(getString(Res.string.mix_files_cannot_read))
            replaced = false
            show(read)
        }
    }

    fun save(file: MixImport, replace: Boolean) {
        viewModelScope.launch {
            val saved = files.save(file, replace)
            replaced = replace
            show(saved)
        }
    }

    private fun show(imported: MixFiles.Imported) {
        if (imported.state == MixFiles.State.FAILED) makeToast(getString(Res.string.mix_files_cannot_save)) else shown.value = imported
    }

    fun close() {
        shown.value = null
    }

    /** All mixes, or only [pair]'s. */
    fun export(uri: Uri, pair: SongPair? = null) {
        viewModelScope.launch {
            makeToast(
                getString(
                    when (files.export(pair) { writePickedFile(uri, it) }) {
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
            val tracks = files.tracks(file)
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
}
