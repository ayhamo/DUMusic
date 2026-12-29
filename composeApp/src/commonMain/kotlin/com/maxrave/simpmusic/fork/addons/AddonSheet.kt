/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.addons

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maxrave.domain.fork.addons.AddonAgent
import com.maxrave.domain.fork.addons.AddonLimits
import com.maxrave.domain.fork.addons.AddonPause
import com.maxrave.domain.fork.addons.AddonRow
import com.maxrave.simpmusic.fork.canvas.CanvasSheet
import com.maxrave.simpmusic.ui.component.ActionButton
import com.maxrave.simpmusic.ui.component.Chip
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.component.SurfaceDarkColors
import com.maxrave.simpmusic.ui.icon.Delete
import com.maxrave.simpmusic.ui.icon.Refresh
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.addons_agent
import simpmusic.composeapp.generated.resources.addons_agent_info
import simpmusic.composeapp.generated.resources.addons_best_quality
import simpmusic.composeapp.generated.resources.addons_limits
import simpmusic.composeapp.generated.resources.addons_limits_auto
import simpmusic.composeapp.generated.resources.addons_limits_gentle
import simpmusic.composeapp.generated.resources.addons_limits_info
import simpmusic.composeapp.generated.resources.addons_limits_none
import simpmusic.composeapp.generated.resources.addons_paused
import simpmusic.composeapp.generated.resources.addons_quality
import simpmusic.composeapp.generated.resources.addons_remove
import simpmusic.composeapp.generated.resources.addons_remove_sure
import simpmusic.composeapp.generated.resources.addons_retry
import kotlin.time.Clock

/** One addon: its quality, the browser it sees, how often it is asked, and how it is doing. */
@Composable
internal fun AddonSheet(
    addon: AddonRow,
    viewModel: AddonsViewModel,
    onDismiss: () -> Unit,
) {
    val pause = pauseOf(addon, viewModel)
    var sure by remember { mutableStateOf(false) }
    // The qualities may have changed since it was added.
    LaunchedEffect(addon.id) { if (addon.usable) viewModel.refresh(addon.id) }

    CanvasSheet(title = addon.name, onDismiss = onDismiss) { colors ->
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            Text(text = addon.host, style = typo().bodySmall, color = colors.subtitle, modifier = Modifier.padding(horizontal = 20.dp))
            if (pause != null) {
                Text(
                    text = pausedText(pause),
                    style = typo().bodyMedium,
                    color = colors.content,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                ActionButton(icon = SimpIcons.Refresh, text = Res.string.addons_retry) { viewModel.retry(addon.id) }
            }
            if (addon.qualities.isNotEmpty()) {
                val best = stringResource(Res.string.addons_best_quality)
                Choice(
                    title = stringResource(Res.string.addons_quality),
                    info = null,
                    options = listOf(null to best) + addon.qualities.map { it.value to it.label },
                    picked = addon.quality,
                    colors = colors,
                ) { viewModel.setQuality(addon.id, it) }
            }
            Choice(
                title = stringResource(Res.string.addons_limits),
                info = stringResource(Res.string.addons_limits_info),
                options = AddonLimits.entries.map { it to it.label() },
                picked = addon.limits,
                colors = colors,
            ) { viewModel.setLimits(addon.id, it) }
            Choice(
                title = stringResource(Res.string.addons_agent),
                info = stringResource(Res.string.addons_agent_info),
                options = AddonAgent.entries.map { it to if (it == AddonAgent.EDGE) "Edge" else "Firefox" },
                picked = addon.agent,
                colors = colors,
            ) { viewModel.setAgent(addon.id, it) }
            ActionButton(icon = SimpIcons.Delete, text = if (sure) Res.string.addons_remove_sure else Res.string.addons_remove) {
                if (sure) viewModel.remove(addon.id) else sure = true
            }
            EndOfModalBottomSheet()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(
    title: String,
    info: String?,
    options: List<Pair<T, String>>,
    picked: T,
    colors: SurfaceDarkColors,
    onPick: (T) -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(text = title, style = typo().titleSmall, color = colors.content)
        if (info != null) Text(text = info, style = typo().bodySmall, color = colors.subtitle)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, label) -> Chip(isSelected = value == picked, text = label) { if (value != picked) onPick(value) } }
        }
    }
}

@Composable
private fun AddonLimits.label(): String =
    when (this) {
        AddonLimits.AUTOMATIC -> stringResource(Res.string.addons_limits_auto)
        AddonLimits.TORBOX -> "TorBox"
        AddonLimits.GENTLE -> stringResource(Res.string.addons_limits_gentle)
        AddonLimits.NONE -> stringResource(Res.string.addons_limits_none)
    }

/** "Set aside for 4 min: said lossless, is mp3", or null while the addon is asked as usual. */
@Composable
internal fun stateText(
    addon: AddonRow,
    viewModel: AddonsViewModel,
): String? = pauseOf(addon, viewModel)?.let { pausedText(it) }

@Composable
private fun pausedText(pause: Pair<String, Long>): String = stringResource(Res.string.addons_paused, pause.second.toString(), pause.first)

/** Why an addon is set aside and for how many minutes still. Equal until a minute is over, so the text is only drawn again then. */
internal fun shownPause(
    pause: AddonPause?,
    nowMs: Long,
): Pair<String, Long>? = pause?.let { it.why to it.minutesLeft(nowMs) }

@Composable
private fun pauseOf(
    addon: AddonRow,
    viewModel: AddonsViewModel,
): Pair<String, Long>? {
    fun read() = shownPause(viewModel.pause(addon.id), Clock.System.now().toEpochMilliseconds())
    val pause by produceState(read(), addon.id, addon.enabled) {
        while (true) {
            value = read()
            delay(1000)
        }
    }
    return pause
}
