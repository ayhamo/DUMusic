/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eygraber.uri.toKmpUri
import com.maxrave.domain.fork.DrawingChange
import com.maxrave.domain.fork.MixFiles
import com.maxrave.domain.fork.MoveStep
import com.maxrave.domain.fork.QueueAnalysis
import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionPicture
import com.maxrave.simpmusic.expect.ui.filePickerResult
import com.maxrave.simpmusic.expect.ui.fileSaverResult
import com.maxrave.simpmusic.ui.component.ImportedDialog
import com.maxrave.simpmusic.ui.icon.KeyboardArrowDown
import com.maxrave.simpmusic.ui.icon.KeyboardArrowRight
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import com.maxrave.simpmusic.viewModel.MixFilesViewModel
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.automix_ov_a_earlier
import simpmusic.composeapp.generated.resources.automix_ov_a_later
import simpmusic.composeapp.generated.resources.automix_ov_analyse_queue
import simpmusic.composeapp.generated.resources.automix_ov_auto_is
import simpmusic.composeapp.generated.resources.automix_ov_b_earlier
import simpmusic.composeapp.generated.resources.automix_ov_b_later
import simpmusic.composeapp.generated.resources.automix_ov_customize
import simpmusic.composeapp.generated.resources.automix_ov_delete_point
import simpmusic.composeapp.generated.resources.automix_ov_done
import simpmusic.composeapp.generated.resources.automix_ov_draw
import simpmusic.composeapp.generated.resources.automix_ov_draw_hint_touch
import simpmusic.composeapp.generated.resources.automix_ov_draw_lane
import simpmusic.composeapp.generated.resources.automix_ov_export_all
import simpmusic.composeapp.generated.resources.automix_ov_export_pair
import simpmusic.composeapp.generated.resources.automix_ov_import
import simpmusic.composeapp.generated.resources.automix_ov_late
import simpmusic.composeapp.generated.resources.automix_ov_late_label
import simpmusic.composeapp.generated.resources.automix_ov_lock_label
import simpmusic.composeapp.generated.resources.automix_ov_locked
import simpmusic.composeapp.generated.resources.automix_ov_no_loop
import simpmusic.composeapp.generated.resources.automix_ov_nudge_a
import simpmusic.composeapp.generated.resources.automix_ov_nudge_b
import simpmusic.composeapp.generated.resources.automix_ov_pick_line
import simpmusic.composeapp.generated.resources.automix_ov_queue
import simpmusic.composeapp.generated.resources.automix_ov_queue_label
import simpmusic.composeapp.generated.resources.automix_ov_repeat
import simpmusic.composeapp.generated.resources.automix_ov_repeat_every
import simpmusic.composeapp.generated.resources.automix_ov_repeat_every_label
import simpmusic.composeapp.generated.resources.automix_ov_repeat_from
import simpmusic.composeapp.generated.resources.automix_ov_repeat_from_label
import simpmusic.composeapp.generated.resources.automix_ov_sorting
import simpmusic.composeapp.generated.resources.automix_ov_stop_analysing
import simpmusic.composeapp.generated.resources.automix_ov_undo
import simpmusic.composeapp.generated.resources.automix_ov_unit_beats
import simpmusic.composeapp.generated.resources.automix_ov_unit_seconds
import simpmusic.composeapp.generated.resources.automix_ov_unplace_label
import simpmusic.composeapp.generated.resources.automix_ov_window
import simpmusic.composeapp.generated.resources.best_mix
import simpmusic.composeapp.generated.resources.mix_files
import simpmusic.composeapp.generated.resources.mix_files_play
import simpmusic.composeapp.generated.resources.restore_order
import simpmusic.composeapp.generated.resources.transition_beat_match
import simpmusic.composeapp.generated.resources.transition_earlier
import simpmusic.composeapp.generated.resources.transition_later
import simpmusic.composeapp.generated.resources.transition_length_auto
import simpmusic.composeapp.generated.resources.transition_lock
import simpmusic.composeapp.generated.resources.transition_reset
import simpmusic.composeapp.generated.resources.transition_style
import simpmusic.composeapp.generated.resources.transition_style_custom

/** What a mix is changed with, under its drawing. */
@Composable
internal fun TransitionControls(
    state: OverviewState,
    viewModel: TransitionViewModel,
) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val picture = state.picture
        if (picture != null) {
            Presets(picture, viewModel)
            Customize(state, picture, viewModel)
            if (state.hasTools) Drawing(state, picture, viewModel)
            BeatMatch(picture, viewModel)
            Window(state, picture, viewModel)
        }
        // Without a picture, what was changed can still go.
        if (picture != null || state.edited || state.canUndo) Actions(state, viewModel)
        Files(state)
        Queue(state, viewModel)
    }
}

/** What stands side by side under a title, on as many lines as it takes. */
@Composable
private fun Titled(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Text(title, style = typo().titleSmall)
        Chips(content)
    }
}

@Composable
private fun Chips(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) { content() }

@Composable
private fun Presets(
    picture: TransitionPicture,
    viewModel: TransitionViewModel,
) = Titled(stringResource(Res.string.transition_style)) {
    val noLoop = picture.overview.noLoop
    for (name in TransitionPicture.PRESETS) {
        val selected = name == picture.preset
        val said = if (name == "auto" && selected) say(Res.string.automix_ov_auto_is, shortKind(picture.kind)) else transitionStyles.said(name)
        MixChip(
            text = said.text(),
            selected = selected,
            why = if (name != "loop" || selected || noLoop == null) null else ({ viewModel.say(say(Res.string.automix_ov_no_loop, noLoop)) }),
        ) { viewModel.ask(TransitionChange.Preset(name)) }
    }
}

@Composable
private fun Customize(
    state: OverviewState,
    picture: TransitionPicture,
    viewModel: TransitionViewModel,
) = Column(Modifier.fillMaxWidth()) {
    TextButton(onClick = viewModel::customize) {
        Icon(
            imageVector = if (state.customize) SimpIcons.KeyboardArrowDown else SimpIcons.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Text(stringResource(Res.string.automix_ov_customize), style = small(), color = LocalContentColor.current)
    }
    if (state.customize) for (lane in picture.shapes) Lane(lane, picture, state.pair, viewModel)
}

/** One curve and a menu of its shapes. */
@Composable
private fun Lane(
    lane: TransitionPicture.Choice,
    picture: TransitionPicture,
    pair: SongPair?,
    viewModel: TransitionViewModel,
) {
    val auto = picture.preset == "auto"
    val names = if (lane.lane == "looping" || !picture.overview.analysed || "draw" in lane.names) lane.names else lane.names + "draw"
    val title = transitionLanes.said(lane.lane).text()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        LaneMark(lane.lane)
        Text(title, style = small(), modifier = Modifier.weight(1f))
        Choose(
            now = (if (auto) say(Res.string.transition_length_auto) else transitionShapes.said(lane.now)).text(),
            label = title,
            choices =
                names.map { name ->
                    val said = if (name == "draw" && name != lane.now) say(Res.string.automix_ov_draw_lane) else transitionShapes.said(name)
                    Choice(said.text(), picked = !auto && name == lane.now)
                },
            enabled = picture.preset != "loop" && picture.preset != "none",
            of = pair,
            modifier = Modifier.widthIn(max = 230.dp),
        ) { index ->
            if (names[index] == "draw") viewModel.start(lane.lane) else viewModel.ask(TransitionChange.Shape(lane.lane, names[index]))
        }
    }
}

/** Which curve is drawn, a part of it over and over, and one step back. */
@Composable
private fun Drawing(
    state: OverviewState,
    picture: TransitionPicture,
    viewModel: TransitionViewModel,
) = Titled(stringResource(Res.string.automix_ov_draw)) {
    val lines = picture.overview.lines
    for ((lane, curves) in drawnCurves) {
        if (state.line !in curves && lines.none { it.lane == lane && (it.byHand || state.customize) }) continue
        for (curve in curves) MixChip(curveNames.said(curve).text(), selected = state.line == curve) { viewModel.pick(curve) }
    }
    MixChip(stringResource(Res.string.automix_ov_done), selected = state.line == null) { viewModel.pick(null) }
    MixChip(stringResource(Res.string.automix_ov_delete_point), enabled = state.point != null, onClick = viewModel::deletePoint)
    MixChip(stringResource(Res.string.automix_ov_undo), enabled = state.canUndo) { viewModel.draw(DrawingChange.Undo) }
    Text(stringResource(Res.string.automix_ov_repeat_from), style = small())
    NumberField(state.repeatFrom, stringResource(Res.string.automix_ov_repeat_from_label), live = true, onDone = viewModel::repeatFrom)
    Text(stringResource(Res.string.automix_ov_repeat_every), style = small())
    NumberField(state.repeatEvery, stringResource(Res.string.automix_ov_repeat_every_label), live = true, onDone = viewModel::repeatEvery)
    Text(
        stringResource(if (picture.overview.unit == "sec") Res.string.automix_ov_unit_seconds else Res.string.automix_ov_unit_beats),
        style = small(),
    )
    MixChip(stringResource(Res.string.automix_ov_repeat), enabled = state.line != null && state.repeatEvery > 0, onClick = viewModel::repeat)
    val name = state.line?.let { curveNames.said(it).text().lowercase() }
    Text(
        text = if (name == null) stringResource(Res.string.automix_ov_pick_line) else stringResource(Res.string.automix_ov_draw_hint_touch, name),
        style = small(),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun BeatMatch(
    picture: TransitionPicture,
    viewModel: TransitionViewModel,
) = Titled(stringResource(Res.string.transition_beat_match)) {
    for (name in TransitionPicture.BEAT_MATCHES) {
        MixChip(
            text = beatMatches.said(name).text(),
            selected = name == picture.beatMatch,
            enabled = picture.preset != "loop" && picture.preset != "none",
        ) { viewModel.ask(TransitionChange.BeatMatch(name)) }
    }
}

/** Where the songs meet: 10 ms either way for each, and when the next one is heard. */
@Composable
private fun Window(
    state: OverviewState,
    picture: TransitionPicture,
    viewModel: TransitionViewModel,
) = Titled(stringResource(Res.string.automix_ov_window)) {
    val off = windowOff(picture, state.heard)
    val why = off?.let { { viewModel.say(it) } }
    for (outgoing in listOf(true, false)) {
        for (later in listOf(false, true)) {
            val step = stringResource(if (later) Res.string.transition_later else Res.string.transition_earlier)
            val label =
                when {
                    outgoing && later -> Res.string.automix_ov_a_later
                    outgoing -> Res.string.automix_ov_a_earlier
                    later -> Res.string.automix_ov_b_later
                    else -> Res.string.automix_ov_b_earlier
                }
            MixChip(
                text = stringResource(if (outgoing) Res.string.automix_ov_nudge_a else Res.string.automix_ov_nudge_b, step),
                label = stringResource(label),
                why = why,
            ) { viewModel.move(outgoing, if (later) NUDGE_SEC else -NUDGE_SEC, MoveStep.NUDGE) }
        }
    }
    MixChip(
        text = stringResource(Res.string.transition_length_auto),
        selected = !picture.overview.placed,
        label = stringResource(Res.string.automix_ov_unplace_label),
        why = why,
    ) { if (picture.overview.placed) viewModel.ask(TransitionChange.Unplace) }
    Text(stringResource(Res.string.automix_ov_late), style = small())
    NumberField(
        value = (picture.overview.to.lateSec * 100).roundToInt() / 100.0,
        label = stringResource(Res.string.automix_ov_late_label),
        of = state.pair,
        enabled = off == null,
    ) { viewModel.put(TransitionChange.Late(it.coerceAtMost(MOST_LATE_SEC))) }
    Text(stringResource(Res.string.automix_ov_unit_seconds), style = small())
}

private const val NUDGE_SEC = 0.01
private const val MOST_LATE_SEC = 60.0

@Composable
private fun Actions(
    state: OverviewState,
    viewModel: TransitionViewModel,
) = Chips {
    val picture = state.picture
    if (picture != null) {
        MixChip(
            text = stringResource(if (picture.locked) Res.string.automix_ov_locked else Res.string.transition_lock),
            selected = picture.locked,
            enabled = state.edited,
            label = stringResource(Res.string.automix_ov_lock_label),
        ) { viewModel.put(TransitionChange.Lock(!picture.locked)) }
    }
    MixChip(stringResource(Res.string.transition_reset), enabled = state.edited) { viewModel.put(TransitionChange.Reset) }
    if (state.canUndo && !state.hasTools) MixChip(stringResource(Res.string.automix_ov_undo)) { viewModel.draw(DrawingChange.Undo) }
    if (state.edited) {
        Text(
            text = stringResource(Res.string.transition_style_custom),
            style = small(),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun Files(
    state: OverviewState,
    files: MixFilesViewModel = koinViewModel(),
) = Titled(stringResource(Res.string.mix_files)) {
    val imported by files.imported.collectAsStateWithLifecycle()
    // Only what was imported since this was opened is told.
    var told by remember { mutableStateOf(false) }
    val overview = state.overview
    var exporting by remember { mutableStateOf<SongPair?>(null) }
    val import =
        filePickerResult {
            if (it != null) {
                told = true
                files.import(it.toKmpUri())
            }
        }
    val exportPair =
        fileSaverResult(pairFile(overview?.from?.track?.title.orEmpty(), overview?.to?.track?.title.orEmpty()), JSON) { uri ->
            val pair = exporting
            if (uri != null && pair != null) files.export(uri.toKmpUri(), pair)
        }
    val exportAll = fileSaverResult("mixes-${today()}.json", JSON) { it?.let { uri -> files.export(uri.toKmpUri()) } }
    MixChip(stringResource(Res.string.automix_ov_import)) { import.launch() }
    MixChip(stringResource(Res.string.automix_ov_export_pair), enabled = state.edited) {
        exporting = state.pair
        exportPair.launch()
    }
    MixChip(stringResource(Res.string.automix_ov_export_all)) { exportAll.launch() }
    val read = imported
    val asks = read?.state == MixFiles.State.ASKS
    val playable = read?.takeIf { it.state != MixFiles.State.REFUSED }?.file?.takeIf { it.songs.isNotEmpty() }
    MixChip(stringResource(Res.string.mix_files_play), enabled = playable != null) { playable?.let(files::play) }
    if (read != null && told && !asks) Text(became(read.file, files.replaced).text(), style = small(), modifier = Modifier.fillMaxWidth())
    if (read != null && asks) ImportedDialog(read, files)
}

private const val JSON = "application/json"

private fun today() = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date

@Composable
private fun Queue(
    state: OverviewState,
    viewModel: TransitionViewModel,
) = Titled(stringResource(Res.string.automix_ov_queue)) {
    val analysis = state.overview?.queue
    val running = analysis?.state == QueueAnalysis.State.RUNNING
    MixChip(stringResource(Res.string.best_mix), enabled = !state.sorting && state.canSort, onClick = viewModel::sort)
    MixChip(stringResource(Res.string.restore_order), enabled = !state.sorting && state.canRestore, onClick = viewModel::restore)
    MixChip(
        text = stringResource(if (running) Res.string.automix_ov_stop_analysing else Res.string.automix_ov_analyse_queue),
        enabled = analysis != null,
        label = if (running) null else stringResource(Res.string.automix_ov_queue_label),
    ) { viewModel.analyse(!running) }
    val ordered = if (state.sorting) say(Res.string.automix_ov_sorting) else state.ordered
    for (line in listOfNotNull(ordered, analysis?.let(::analysed))) Text(line.text(), style = small(), modifier = Modifier.fillMaxWidth())
}
