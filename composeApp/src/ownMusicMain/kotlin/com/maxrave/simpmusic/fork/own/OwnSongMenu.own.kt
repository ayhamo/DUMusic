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
package com.maxrave.simpmusic.fork.own

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.maxrave.common.fork.isOwnSong
import com.maxrave.common.fork.isOwnStation
import com.maxrave.simpmusic.ui.component.ActionButton
import com.maxrave.simpmusic.ui.icon.Info
import com.maxrave.simpmusic.ui.icon.PlaylistAdd
import com.maxrave.simpmusic.ui.icon.SimpIcons
import org.koin.compose.koinInject
import org.simpmusic.fork.ownmusic.OwnPlaylists
import org.simpmusic.fork.ownmusic.OwnMixes
import org.simpmusic.fork.sources.model.SourceKey
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.own_info
import simpmusic.composeapp.generated.resources.own_playlist_add

@Composable
actual fun OwnSongMenu(
    videoId: String,
    onDone: () -> Unit,
) {
    val song = remember(videoId) { ownSongKey(videoId) } ?: return
    var info by remember { mutableStateOf(false) }
    val playlists = koinInject<OwnPlaylists>()
    val canAdd by produceState(false, song) { value = playlists.canEdit(song) }
    var adding by remember { mutableStateOf(false) }
    if (canAdd) ActionButton(icon = SimpIcons.PlaylistAdd, text = Res.string.own_playlist_add) { adding = true }
    ActionButton(icon = SimpIcons.Info, text = Res.string.own_info) { info = true }
    if (adding) OwnAddToPlaylistSheet(song, onDone = onDone, onDismiss = { adding = false })
    if (info) OwnSongInfoSheet(song, onDismiss = { info = false })
}

@Composable
actual fun ownSongHasRadio(videoId: String): Boolean {
    val mixes = koinInject<OwnMixes>()
    val has by produceState(false, videoId) { value = ownSongKey(videoId)?.let { mixes.canStart(it) } == true }
    return has
}

/** Null for a song of YouTube's and for a radio station. */
internal fun ownSongKey(videoId: String): SourceKey? = if (isOwnSong(videoId) && !isOwnStation(videoId)) SourceKey.parse(videoId) else null
