/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
