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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionPicture
import com.maxrave.simpmusic.ui.component.Chip
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.component.SheetHandle
import com.maxrave.simpmusic.ui.component.SheetSurface
import com.maxrave.simpmusic.ui.icon.KeyboardArrowLeft
import com.maxrave.simpmusic.ui.icon.KeyboardArrowRight
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.transition_bars
import simpmusic.composeapp.generated.resources.transition_beat_match
import simpmusic.composeapp.generated.resources.transition_bpm
import simpmusic.composeapp.generated.resources.transition_bpm_change
import simpmusic.composeapp.generated.resources.transition_drag
import simpmusic.composeapp.generated.resources.transition_earlier
import simpmusic.composeapp.generated.resources.transition_later
import simpmusic.composeapp.generated.resources.transition_length
import simpmusic.composeapp.generated.resources.transition_length_auto
import simpmusic.composeapp.generated.resources.transition_lock
import simpmusic.composeapp.generated.resources.transition_lock_description
import simpmusic.composeapp.generated.resources.transition_next_pair
import simpmusic.composeapp.generated.resources.transition_no_loop
import simpmusic.composeapp.generated.resources.transition_no_next
import simpmusic.composeapp.generated.resources.transition_not_analysed
import simpmusic.composeapp.generated.resources.transition_places
import simpmusic.composeapp.generated.resources.transition_preview
import simpmusic.composeapp.generated.resources.transition_preview_preparing
import simpmusic.composeapp.generated.resources.transition_preview_stop
import simpmusic.composeapp.generated.resources.transition_previous_pair
import simpmusic.composeapp.generated.resources.transition_reset
import simpmusic.composeapp.generated.resources.transition_seconds
import simpmusic.composeapp.generated.resources.transition_style
import simpmusic.composeapp.generated.resources.transition_title

/** What is planned between two songs of the queue, and the controls to change it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransitionSheet(
    onDismiss: () -> Unit,
    viewModel: TransitionViewModel = koinViewModel(),
) {
    val shown by viewModel.shown.collectAsStateWithLifecycle()
    val preview by viewModel.preview.collectAsStateWithLifecycle()
    DisposableEffect(viewModel) { onDispose { viewModel.stopPreview() } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        contentColor = Color.Transparent,
        dragHandle = null,
        scrimColor = Color.Black.copy(alpha = .5f),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        SheetSurface(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SheetHandle()
                val pair = shown
                if (pair == null) {
                    Note(stringResource(Res.string.transition_no_next))
                } else {
                    Songs(pair, viewModel::step)
                    val picture = pair.picture
                    if (picture == null) {
                        Note(stringResource(Res.string.transition_not_analysed))
                    } else {
                        Overview(picture, preview, viewModel)
                        Editor(picture, viewModel::change)
                    }
                }
                EndOfModalBottomSheet()
            }
        }
    }
}

@Composable
private fun Songs(
    pair: TransitionViewModel.Shown,
    onStep: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(enabled = !pair.first, onClick = { onStep(-1) }) {
            Icon(SimpIcons.KeyboardArrowLeft, contentDescription = stringResource(Res.string.transition_previous_pair))
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.transition_title), style = typo().titleMedium)
            for (song in listOf(pair.from, pair.to)) Text(song.title, style = typo().bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(enabled = !pair.last, onClick = { onStep(1) }) {
            Icon(SimpIcons.KeyboardArrowRight, contentDescription = stringResource(Res.string.transition_next_pair))
        }
    }
}

@Composable
private fun Overview(
    picture: TransitionPicture,
    preview: TransitionViewModel.Preview?,
    viewModel: TransitionViewModel,
) {
    val movable = !picture.locked && picture.kind != "loop"
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(headline(picture), style = typo().titleSmall)
        Text(stringResource(Res.string.transition_places, clock(picture.fromSec), clock(picture.toSec)), style = typo().bodySmall)
        TransitionWaves(picture, preview?.at, movable) { outgoing, bySec -> viewModel.move(outgoing, bySec, exact = false) }
        if (movable) {
            Text(stringResource(Res.string.transition_drag), style = typo().bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Nudge { viewModel.move(outgoing = true, bySec = it, exact = true) }
                Nudge { viewModel.move(outgoing = false, bySec = it, exact = true) }
            }
        }
        if (picture.preset == "loop" && picture.kind != "loop") Text(stringResource(Res.string.transition_no_loop), style = typo().bodySmall)
        for (note in picture.notes) Text(note, style = typo().bodySmall)
        TextButton(onClick = if (preview == null) viewModel::startPreview else viewModel::stopPreview) {
            Text(
                stringResource(
                    when {
                        preview == null -> Res.string.transition_preview
                        preview.at == null -> Res.string.transition_preview_preparing
                        else -> Res.string.transition_preview_stop
                    },
                ),
            )
        }
    }
}

/** 10 ms either way for one song. */
@Composable
private fun Nudge(onMove: (bySec: Double) -> Unit) {
    Row {
        TextButton(onClick = { onMove(-0.01) }) { Text(stringResource(Res.string.transition_earlier), style = typo().bodySmall) }
        TextButton(onClick = { onMove(0.01) }) { Text(stringResource(Res.string.transition_later), style = typo().bodySmall) }
    }
}

@Composable
private fun Editor(
    picture: TransitionPicture,
    onChange: (TransitionChange) -> Unit,
) {
    val open = !picture.locked
    if (open) {
        Choices(stringResource(Res.string.transition_style), TransitionPicture.PRESETS, picture.preset, { stringResource(transitionStyles.getValue(it)) }) {
            onChange(TransitionChange.Preset(it))
        }
        if (picture.preset != "loop") {
            Choices(
                title = stringResource(Res.string.transition_length),
                options = TransitionPicture.LENGTHS,
                now = picture.length,
                name = { if (it == 0) stringResource(Res.string.transition_length_auto) else stringResource(Res.string.transition_bars, it) },
            ) { onChange(TransitionChange.Bars(it)) }
            Choices(stringResource(Res.string.transition_beat_match), TransitionPicture.BEAT_MATCHES, picture.beatMatch, { stringResource(beatMatches.getValue(it)) }) {
                onChange(TransitionChange.BeatMatch(it))
            }
        }
        if (picture.preset == "custom") for (choice in picture.shapes) Shape(choice) { onChange(TransitionChange.Shape(choice.lane, it)) }
    }
    if (picture.edited) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.transition_lock), style = typo().titleSmall)
                Text(stringResource(Res.string.transition_lock_description), style = typo().bodySmall)
            }
            Switch(checked = picture.locked, onCheckedChange = { onChange(TransitionChange.Lock(it)) })
        }
        if (open) {
            TextButton(modifier = Modifier.padding(horizontal = 16.dp), onClick = { onChange(TransitionChange.Reset) }) {
                Text(stringResource(Res.string.transition_reset))
            }
        }
    }
}

@Composable
private fun <T> Choices(
    title: String,
    options: List<T>,
    now: T,
    name: @Composable (T) -> String,
    onPick: (T) -> Unit,
) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(title, style = typo().titleSmall, modifier = Modifier.padding(horizontal = 16.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (option in options) Chip(isSelected = option == now, text = name(option)) { onPick(option) }
        }
    }
}

/** One curve and a menu of its shapes. */
@Composable
private fun Shape(
    choice: TransitionPicture.Choice,
    onPick: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().clickable { open = true }.padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(stringResource(transitionLanes.getValue(choice.lane)), style = typo().titleSmall)
        Box {
            Text(shapeName(choice.now), style = typo().bodyMedium)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                for (name in choice.names) {
                    DropdownMenuItem(
                        text = { Text(shapeName(name), style = typo().bodyMedium) },
                        onClick = {
                            open = false
                            onPick(name)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, style = typo().bodyMedium, modifier = Modifier.padding(16.dp))

@Composable
private fun shapeName(name: String): String = transitionShapes[name]?.let { stringResource(it) } ?: name

/** "Blend · 8 bars · 120 → 124 BPM · 16.0 s". */
@Composable
private fun headline(picture: TransitionPicture): String {
    val from = picture.fromBpm.roundToInt()
    val to = picture.toBpm.roundToInt()
    val bpm = if (from == to) stringResource(Res.string.transition_bpm, from) else stringResource(Res.string.transition_bpm_change, from, to)
    return listOfNotNull(
        stringResource(transitionKinds.getValue(picture.kind)),
        if (picture.bars > 0) stringResource(Res.string.transition_bars, picture.bars) else null,
        bpm.takeIf { from > 0 && to > 0 },
        stringResource(Res.string.transition_seconds, tenths(picture.seconds)),
    ).joinToString(" · ")
}

private fun tenths(sec: Double): String = (sec * 10).roundToInt().let { "${it / 10}.${it % 10}" }

/** "3:12.4". */
private fun clock(sec: Double): String {
    val all = (sec.coerceAtLeast(0.0) * 10).roundToInt()
    return "${all / 600}:${(all / 10 % 60).toString().padStart(2, '0')}.${all % 10}"
}
