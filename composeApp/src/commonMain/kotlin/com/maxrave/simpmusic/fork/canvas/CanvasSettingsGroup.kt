/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.canvas

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.fork.canvas.CanvasSettings
import com.maxrave.fork.canvas.CanvasSource
import com.maxrave.simpmusic.extension.bytesToMB
import com.maxrave.simpmusic.ui.component.SettingGroup
import com.maxrave.simpmusic.ui.component.SettingItem
import com.maxrave.simpmusic.viewModel.SettingAlertState
import com.maxrave.simpmusic.viewModel.SettingBasicAlertState
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.best_part_info
import simpmusic.composeapp.generated.resources.best_part_switch
import simpmusic.composeapp.generated.resources.cancel
import simpmusic.composeapp.generated.resources.fork_artwork_canvas
import simpmusic.composeapp.generated.resources.canvas_cache_limit
import simpmusic.composeapp.generated.resources.canvas_order
import simpmusic.composeapp.generated.resources.change
import simpmusic.composeapp.generated.resources.clear
import simpmusic.composeapp.generated.resources.clear_music_video_loops
import simpmusic.composeapp.generated.resources.music_video_canvas
import simpmusic.composeapp.generated.resources.music_video_canvas_info
import simpmusic.composeapp.generated.resources.music_video_loops

/** Settings, "Canvas": the music video source, the order of all sources, the best part, and how much is kept. */
@Composable
fun CanvasSettingsGroup(
    onAlert: (SettingAlertState) -> Unit,
    onConfirm: (SettingBasicAlertState) -> Unit,
    viewModel: CanvasSettingsViewModel = koinViewModel(),
) {
    val musicVideo by viewModel.musicVideo.collectAsStateWithLifecycle()
    val bestPart by viewModel.bestPart.collectAsStateWithLifecycle()
    val order by viewModel.order.collectAsStateWithLifecycle()
    val limitMb by viewModel.limitMb.collectAsStateWithLifecycle()
    val loopsSize by viewModel.loopsSize.collectAsStateWithLifecycle()
    var showOrder by remember { mutableStateOf(false) }

    val limitTitle = stringResource(Res.string.canvas_cache_limit)
    val clearTitle = stringResource(Res.string.clear_music_video_loops)
    val changeLabel = stringResource(Res.string.change)
    val clearLabel = stringResource(Res.string.clear)
    val cancelLabel = stringResource(Res.string.cancel)
    val sources = order.filter { it != CanvasSource.MUSIC_VIDEO || viewModel.makesLoops }

    SettingGroup(title = stringResource(Res.string.fork_artwork_canvas)) {
        if (viewModel.makesLoops) {
            SettingItem(
                title = stringResource(Res.string.music_video_canvas),
                subtitle = stringResource(Res.string.music_video_canvas_info),
                switch = (musicVideo to { viewModel.setMusicVideo(it) }),
            )
        }
        SettingItem(
            title = stringResource(Res.string.canvas_order),
            subtitle = sources.map { it.label() }.joinToString(", "),
            onClick = { showOrder = true },
        )
        SettingItem(
            title = stringResource(Res.string.best_part_switch),
            subtitle = stringResource(Res.string.best_part_info),
            switch = (bestPart to { viewModel.setBestPart(it) }),
        )
        SettingItem(
            title = limitTitle,
            subtitle = limitMb?.let(::megabytes).orEmpty(),
            onClick = {
                onAlert(
                    SettingAlertState(
                        title = limitTitle,
                        selectOne = SettingAlertState.SelectData(CanvasSettings.LIMITS_MB.map { (it == limitMb) to megabytes(it) }),
                        confirm =
                            changeLabel to { state ->
                                CanvasSettings.LIMITS_MB
                                    .find { megabytes(it) == state.selectOne?.getSelected() }
                                    ?.let(viewModel::setLimitMb)
                            },
                        dismiss = cancelLabel,
                    ),
                )
            },
        )
        if (viewModel.makesLoops) {
            SettingItem(
                title = stringResource(Res.string.music_video_loops),
                subtitle = "${loopsSize.bytesToMB()} MB",
                onClick = {
                    onConfirm(SettingBasicAlertState(title = clearTitle, confirm = clearLabel to { viewModel.clearLoops() }, dismiss = cancelLabel))
                },
            )
        }
    }
    if (showOrder) {
        CanvasOrderSheet(order = sources, onOrder = viewModel::setOrder, onDismiss = { showOrder = false })
    }
}

private fun megabytes(count: Int) = "$count MB"
