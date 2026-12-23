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
package com.maxrave.simpmusic.fork.addons

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.metadata.Lyrics
import com.maxrave.domain.fork.addons.AddonDownloads
import com.maxrave.domain.fork.addons.SaveFailure
import com.maxrave.domain.fork.addons.SavingSong
import com.maxrave.domain.fork.addons.SongToSave
import com.maxrave.simpmusic.expect.getDownloadFolderPath
import com.maxrave.simpmusic.ui.component.ActionButton
import com.maxrave.simpmusic.ui.icon.Download
import com.maxrave.simpmusic.ui.icon.SimpIcons
import multiplatform.network.cmptoast.ToastGravity
import multiplatform.network.cmptoast.showToast
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.getKoin
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.addons_save
import simpmusic.composeapp.generated.resources.addons_save_disk
import simpmusic.composeapp.generated.resources.addons_save_done
import simpmusic.composeapp.generated.resources.addons_save_limit
import simpmusic.composeapp.generated.resources.addons_save_loading
import simpmusic.composeapp.generated.resources.addons_save_looking
import simpmusic.composeapp.generated.resources.addons_save_metered
import simpmusic.composeapp.generated.resources.addons_save_network
import simpmusic.composeapp.generated.resources.addons_save_none

/** "Save lossless file" in the playing song's menu. The row itself says how far it is; a tap while it works stops it. */
@Composable
internal fun SaveSongRow(
    song: SongEntity,
    lyrics: Lyrics?,
) {
    val koin = getKoin()
    val downloads = remember(koin) { koin.getOrNull<AddonDownloads>() } ?: return
    val offered by downloads.offered.collectAsStateWithLifecycle()
    if (!offered) return
    val state by downloads.state.collectAsStateWithLifecycle()
    val saving = state?.takeIf { it.videoId == song.videoId }
    val notWritten = stringResource(Res.string.addons_save_disk)
    val askAndSave =
        rememberSavePermission { granted ->
            if (!granted) {
                showToast(notWritten, ToastGravity.Bottom)
                return@rememberSavePermission
            }
            downloads.save(
                SongToSave(
                    videoId = song.videoId,
                    title = song.title,
                    artists = song.artistName.orEmpty(),
                    album = song.albumName,
                    durationSec = song.durationSeconds.takeIf { it > 0 }?.toDouble(),
                    coverUrl = song.thumbnails,
                    lyrics = lyrics?.lines,
                    folder = getDownloadFolderPath(),
                ),
            )
        }
    ActionButton(icon = SimpIcons.Download, text = null, textString = saving.text()) {
        if (state is SavingSong.Looking || state is SavingSong.Loading) {
            // Another song's isn't stopped from here.
            if (saving != null) downloads.cancel()
        } else {
            askAndSave()
        }
    }
}

@Composable
private fun SavingSong?.text(): String =
    when (this) {
        null -> stringResource(Res.string.addons_save)
        is SavingSong.AskMobileData -> stringResource(Res.string.addons_save_metered)
        is SavingSong.Looking -> stringResource(Res.string.addons_save_looking)
        is SavingSong.Loading -> stringResource(Res.string.addons_save_loading, percent?.let { "$it%" }.orEmpty())
        is SavingSong.Done -> stringResource(Res.string.addons_save_done, fileName)
        is SavingSong.Failed ->
            stringResource(
                when (why) {
                    SaveFailure.NO_LOSSLESS_COPY -> Res.string.addons_save_none
                    SaveFailure.LIMIT_REACHED -> Res.string.addons_save_limit
                    SaveFailure.NETWORK -> Res.string.addons_save_network
                    SaveFailure.DISK -> Res.string.addons_save_disk
                },
            )
    }
