/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.maxrave.domain.fork.MixOverview
import com.maxrave.domain.fork.MoveStep
import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionPicture
import com.maxrave.domain.fork.addons.ComingCopy
import com.maxrave.simpmusic.fork.addons.playingQuality
import com.maxrave.simpmusic.fork.spotify.ConfirmDialog
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.component.SheetHandle
import com.maxrave.simpmusic.ui.component.SheetSurface
import com.maxrave.simpmusic.ui.icon.KeyboardArrowLeft
import com.maxrave.simpmusic.ui.icon.KeyboardArrowRight
import com.maxrave.simpmusic.ui.icon.PlayArrow
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.icon.Stop
import com.maxrave.simpmusic.ui.theme.typo
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.automix_ov_high
import simpmusic.composeapp.generated.resources.automix_ov_loop_length
import simpmusic.composeapp.generated.resources.automix_ov_low
import simpmusic.composeapp.generated.resources.automix_ov_mid
import simpmusic.composeapp.generated.resources.automix_ov_nothing_queued
import simpmusic.composeapp.generated.resources.automix_ov_pause
import simpmusic.composeapp.generated.resources.automix_ov_play
import simpmusic.composeapp.generated.resources.automix_ov_replace
import simpmusic.composeapp.generated.resources.automix_ov_replace_many
import simpmusic.composeapp.generated.resources.automix_ov_replace_text
import simpmusic.composeapp.generated.resources.mix_files_replace
import simpmusic.composeapp.generated.resources.transition_bars
import simpmusic.composeapp.generated.resources.transition_bpm
import simpmusic.composeapp.generated.resources.transition_length
import simpmusic.composeapp.generated.resources.transition_length_auto
import simpmusic.composeapp.generated.resources.transition_next_pair
import simpmusic.composeapp.generated.resources.transition_preview
import simpmusic.composeapp.generated.resources.transition_preview_preparing
import simpmusic.composeapp.generated.resources.transition_preview_stop
import simpmusic.composeapp.generated.resources.transition_previous_pair
import simpmusic.composeapp.generated.resources.transition_title

/** The mix between two songs of the queue: to look at, to change and to listen to. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransitionSheet(
    onDismiss: () -> Unit,
    viewModel: TransitionViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    DisposableEffect(viewModel) {
        viewModel.opened()
        onDispose { viewModel.closed() }
    }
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
            Column(Modifier.imePadding().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SheetHandle()
                // A song under the finger makes a new state at every move, and only the remark shows it.
                val still = state.copy(moving = null).let { remember(it) { it } }
                Head(still, viewModel::step)
                Card(still, state.remark(), viewModel)
                TransitionControls(still, viewModel)
                EndOfModalBottomSheet()
            }
        }
    }
    val asked = state.asked ?: return
    ConfirmDialog(
        title = stringResource(if (asked.several) Res.string.automix_ov_replace_many else Res.string.automix_ov_replace),
        text = stringResource(Res.string.automix_ov_replace_text),
        confirm = stringResource(Res.string.mix_files_replace),
        onConfirm = { viewModel.answer(true) },
        onDismiss = { viewModel.answer(false) },
    )
}

/** What the mix is and why, and the way to the other pairs. */
@Composable
private fun Head(
    state: OverviewState,
    onStep: (Int) -> Unit,
) = Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(stringResource(Res.string.transition_title), style = typo().titleMedium)
        Text((state.picture?.let(::headline) ?: nothing(state.answered, state.overview)).text(), style = typo().bodySmall)
    }
    IconButton(enabled = state.steps > 0, onClick = { onStep(-1) }) {
        Icon(SimpIcons.KeyboardArrowLeft, contentDescription = stringResource(Res.string.transition_previous_pair))
    }
    IconButton(enabled = state.overview?.last == false, onClick = { onStep(1) }) {
        Icon(SimpIcons.KeyboardArrowRight, contentDescription = stringResource(Res.string.transition_next_pair))
    }
}

/** The drawing between its two songs. */
@Composable
private fun Card(
    state: OverviewState,
    remark: Said?,
    viewModel: TransitionViewModel,
) = Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
) {
    Column(Modifier.padding(horizontal = 10.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val overview = state.overview
        val picture = state.picture
        val inks = mixInks()
        if (overview != null) SongRow(overview.from, inks.from, inks.key)
        if (picture != null) {
            Well(state, picture, viewModel)
        } else {
            Text(
                text = nothing(state.answered, overview).text(),
                style = typo().bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
            )
        }
        if (overview != null) {
            SongRow(overview.to, inks.to, inks.key)
            Progress(state)
            Legend(state, inks, viewModel)
        }
        // Two lines' room, so that what is under it stays while a song is dragged.
        remark?.let { Text(it.text(), style = small(), minLines = 2, modifier = Modifier.fillMaxWidth()) }
    }
}

/** A song beside the drawing: its cover, its names, and what mixes go by. */
@Composable
private fun SongRow(
    song: MixOverview.Song?,
    color: Color,
    key: Color,
) = Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
) {
    if (song == null) {
        Text(stringResource(Res.string.automix_ov_nothing_queued), style = small())
        return@Row
    }
    val track = song.track
    val facts = song.facts
    Box(Modifier.size(width = 3.dp, height = 32.dp).background(color, CircleShape))
    AsyncImage(
        model = track.thumbnails?.lastOrNull()?.url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(4.dp)),
    )
    Column(Modifier.weight(1f)) {
        Text(track.title, style = typo().titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(track.artists.orEmpty().joinToString { it.name }, style = small(), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (facts != null) Text(stringResource(Res.string.transition_bpm, facts.bpm.roundToInt()), style = small(), maxLines = 1)
    val camelot = facts?.camelot
    if (camelot != null) {
        val name = facts.key ?: camelot
        Text(
            text = camelot,
            style = small(),
            fontWeight = FontWeight.Bold,
            color = key,
            maxLines = 1,
            modifier =
                Modifier
                    .background(key.copy(alpha = 0.2f), CircleShape)
                    .padding(horizontal = 9.dp, vertical = 2.dp)
                    .semantics { contentDescription = name },
        )
    }
    val seconds = facts?.seconds ?: track.durationSeconds?.toDouble()
    if (seconds != null) Text(minutes(seconds), style = small(), maxLines = 1)
}

private val DRAWN = 220.dp

/** The drawing, with the button and the length on the mix's window. */
@Composable
private fun Well(
    state: OverviewState,
    picture: TransitionPicture,
    viewModel: TransitionViewModel,
) = BoxWithConstraints(Modifier.fillMaxWidth().height(DRAWN + TOUCH / 2)) {
    // Changes 20 times a second, so it is not read here.
    val at = viewModel.at.collectAsStateWithLifecycle()
    TransitionWaves(
        picture = picture,
        playedAt = { at.value?.takeIf { it in picture.overview.start..picture.overview.end } },
        movable = state.drawn == null && windowOff(picture, state.heard) == null,
        drawnCurve = state.drawn,
        selected = state.point,
        onSelect = viewModel::select,
        onMove = { outgoing, bySec -> viewModel.move(outgoing, bySec, MoveStep.BEATS) },
        onDragging = viewModel::dragging,
        onDraw = { viewModel.draw(it) },
        modifier = Modifier.height(DRAWN),
    )
    val window = remember(picture, constraints.maxWidth) { windowOnScreen(picture, constraints.maxWidth.toFloat()) }
    val middle = (window.start + window.endInclusive) / 2
    val drawn = with(LocalDensity.current) { DRAWN.toPx() }
    val near by remember(state) { derivedStateOf { state.isNear(at.value) } }
    PlayButton(state, near, viewModel, Modifier.centredAt(middle, drawn / 2))
    Length(picture, state.pair, viewModel, Modifier.centredAt(middle, drawn))
}

/** The player's own button while the mix is near or heard, or else the mix alone. */
@Composable
private fun PlayButton(
    state: OverviewState,
    near: Boolean,
    viewModel: TransitionViewModel,
    modifier: Modifier,
) {
    val control by viewModel.control.collectAsStateWithLifecycle()
    val previewing = state.preview != OverviewState.Preview.NONE
    val stops = previewing || (near && control.isPlaying)
    val label =
        when {
            near -> if (control.isPlaying) Res.string.automix_ov_pause else Res.string.automix_ov_play
            state.hearing || state.preview == OverviewState.Preview.PREPARING -> Res.string.transition_preview_preparing
            previewing -> Res.string.transition_preview_stop
            else -> Res.string.transition_preview
        }
    val enabled = near || previewing || state.canPreview
    val scheme = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .alpha(if (enabled) 1f else 0.5f)
                .clickable(enabled = enabled, onClick = viewModel::press)
                .size(width = 48.dp, height = TOUCH),
    ) {
        Box(Modifier.size(width = 44.dp, height = 30.dp).background(scheme.primary, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (stops) SimpIcons.Stop else SimpIcons.PlayArrow,
                contentDescription = stringResource(label),
                tint = scheme.onPrimary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun Length(
    picture: TransitionPicture,
    pair: SongPair?,
    viewModel: TransitionViewModel,
    modifier: Modifier,
) {
    val loop = picture.preset == "loop" || picture.kind == "loop"
    Choose(
        now = length(picture).text(),
        label = stringResource(if (loop) Res.string.automix_ov_loop_length else Res.string.transition_length),
        choices =
            TransitionPicture.LENGTHS.map { bars ->
                val name = if (bars == 0) stringResource(Res.string.transition_length_auto) else stringResource(Res.string.transition_bars, bars)
                Choice(name, picked = bars == picture.length, enabled = !loop || bars == 0)
            },
        enabled = picture.preset != "none",
        of = pair,
        pill = true,
        modifier = modifier,
    ) { viewModel.ask(TransitionChange.Bars(TransitionPicture.LENGTHS[it])) }
}

/** What is being done for the mix. The row keeps its room; a mix that is heard needs none of it. */
@Composable
private fun Progress(state: OverviewState) {
    val overview = state.overview ?: return
    val coming = playingQuality()?.takeIf { it.videoId == overview.from.track.videoId }?.coming
    val doing = if (state.heard) null else doing(state, coming)
    if (doing == null && !state.hasTold) return
    val scheme = MaterialTheme.colorScheme
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 26.dp),
    ) {
        if (doing == null) return@Column
        Text(doing.said.text(), style = small(), color = if (doing.failed) scheme.error else scheme.onSurfaceVariant)
        val done = doing.done
        val bar = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
        if (done != null) {
            LinearProgressIndicator(progress = { done }, modifier = bar)
        } else if (doing.goesOn) {
            LinearProgressIndicator(modifier = bar)
        }
    }
}

/** The analysis first, then what the button is waiting for, then an addon's copy. */
private fun doing(
    state: OverviewState,
    coming: ComingCopy?,
): Doing? {
    val analysis = state.overview?.progress
    return when {
        analysis != null -> analysing(analysis, state.overview?.ofNext == true)
        state.hearing || state.preview == OverviewState.Preview.PREPARING -> Doing(say(Res.string.transition_preview_preparing), goesOn = true)
        else -> coming?.let(::copying)
    }
}

@Composable
private fun Legend(
    state: OverviewState,
    inks: MixInks,
    viewModel: TransitionViewModel,
) {
    val style = small().copy(fontSize = 11.sp)

    @Composable
    fun Key(
        name: String,
        mark: @Composable () -> Unit,
    ) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        mark()
        Text(name, style = style)
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Key(stringResource(Res.string.automix_ov_low)) { Mark(inks.low, bar = false) }
        Key(stringResource(Res.string.automix_ov_mid)) { Mark(inks.midEdge, bar = false) }
        Key(stringResource(Res.string.automix_ov_high)) { Mark(inks.high, bar = false) }
        for (lane in listOf("volume", "eq", "effect", "fx")) Key(transitionLanes.said(lane).text()) { LaneMark(lane) }
        state.picture?.let { Remaining(it, state, viewModel) }
    }
}

/** "Mix in 0:12". */
@Composable
private fun Remaining(
    picture: TransitionPicture,
    state: OverviewState,
    viewModel: TransitionViewModel,
) {
    val at = viewModel.at.collectAsStateWithLifecycle()
    val control by viewModel.control.collectAsStateWithLifecycle()
    val paused = state.preview == OverviewState.Preview.NONE && !control.isPlaying
    val clock by remember(picture, paused) { derivedStateOf { mixClock(at.value, picture, paused) } }
    clock?.let { Text(it.text(), style = small().copy(fontSize = 11.sp)) }
}
