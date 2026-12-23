/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.own

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.simpmusic.ui.component.ActionButton
import com.maxrave.simpmusic.ui.icon.DownloadForOffline
import com.maxrave.simpmusic.ui.icon.DownloadForOfflineOutlined
import com.maxrave.simpmusic.ui.icon.SimpIcons
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.ownmusic.OwnPage
import org.simpmusic.fork.ownmusic.kept.KeptList
import org.simpmusic.fork.ownmusic.ownCoverOf
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.own_keep
import simpmusic.composeapp.generated.resources.own_keep_remove

/** The colour SimpMusic gives a finished download. */
private val DONE = Color(0xFF00A0CB)

/** Keeps the album or playlist of [page] on this device, or takes it off again. The ring shows how far it is. */
@Composable
internal fun KeepPageButton(
    page: OwnPage,
    viewModel: KeptViewModel = koinViewModel(),
) {
    if (page.key.kind != ItemKind.Album && page.key.kind != ItemKind.Playlist) return
    val state by viewModel.state.collectAsStateWithLifecycle()
    val kept = state.lists.find { it.list.key == page.key }
    if (kept == null && !viewModel.canKeep(page.key)) return
    IconButton(
        onClick = {
            if (kept == null) {
                viewModel.keep(KeptList(page.key, page.title, page.subtitle, page.cover, page.songs))
            } else {
                viewModel.remove(page.key)
            }
        },
        modifier = Modifier.size(56.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (kept != null && !kept.whole) {
                val part = if (kept.wanted == 0) 0f else kept.have.toFloat() / kept.wanted
                CircularProgressIndicator(progress = { part }, strokeWidth = 2.dp, modifier = Modifier.size(40.dp))
            }
            Icon(
                imageVector = if (kept?.whole == true) SimpIcons.DownloadForOffline else SimpIcons.DownloadForOfflineOutlined,
                contentDescription = stringResource(if (kept == null) Res.string.own_keep else Res.string.own_keep_remove),
                tint = if (kept?.whole == true) DONE else LocalContentColor.current,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

/** The same for one song, in its menu. */
@Composable
internal fun KeepSongRow(
    songId: String,
    title: String,
    thumbnail: String?,
    viewModel: KeptViewModel = koinViewModel(),
) {
    val key = SourceKey.parse(songId)?.takeIf { it.kind == ItemKind.Song } ?: return
    val state by viewModel.state.collectAsStateWithLifecycle()
    val kept = state.lists.any { row -> row.list.wanted.any { it.key == key } }
    if (!kept && !viewModel.canKeep(key)) return
    ActionButton(
        icon = if (kept) SimpIcons.DownloadForOffline else SimpIcons.DownloadForOfflineOutlined,
        iconColor = if (kept) DONE else Color.Unspecified,
        text = if (kept) Res.string.own_keep_remove else Res.string.own_keep,
    ) {
        if (kept) viewModel.remove(key) else viewModel.keep(KeptList(key, title, cover = ownCoverOf(thumbnail)))
    }
}
