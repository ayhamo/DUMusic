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

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.domain.fork.OwnPrefs
import com.maxrave.simpmusic.Platform
import com.maxrave.simpmusic.fork.ForkSwitchItem
import com.maxrave.simpmusic.fork.canvas.CanvasSheet
import com.maxrave.simpmusic.getPlatform
import com.maxrave.simpmusic.ui.component.ActionButton
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.component.SettingItem
import com.maxrave.simpmusic.ui.component.SurfaceDarkColors
import com.maxrave.simpmusic.ui.icon.Delete
import com.maxrave.simpmusic.ui.icon.Refresh
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.ownmusic.kept.KeptProgress
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.own_keep_mobile
import simpmusic.composeapp.generated.resources.own_keep_mobile_info
import simpmusic.composeapp.generated.resources.own_keep_remove
import simpmusic.composeapp.generated.resources.own_kept
import simpmusic.composeapp.generated.resources.own_kept_check
import simpmusic.composeapp.generated.resources.own_kept_remove_all

/** Settings: what is kept offline, how much room it takes, and whether mobile data may be used for it. */
@Composable
internal fun KeptSettings(viewModel: KeptViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    SettingItem(title = stringResource(Res.string.own_kept), subtitle = state.summary(), onClick = { open = true })
    if (getPlatform() == Platform.Android) {
        ForkSwitchItem(
            key = OwnPrefs.KEEP_ON_MOBILE,
            title = stringResource(Res.string.own_keep_mobile),
            subtitle = stringResource(Res.string.own_keep_mobile_info),
        )
    }
    if (!open) return
    CanvasSheet(title = stringResource(Res.string.own_kept), onDismiss = { open = false }) { colors ->
        Text(
            text = state.summary(),
            style = typo().bodyMedium,
            color = colors.subtitle,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
            items(state.lists, key = { it.list.key.toString() }) { kept -> KeptRow(kept, colors) { viewModel.remove(kept.list.key) } }
        }
        if (state.lists.isNotEmpty()) {
            ActionButton(icon = SimpIcons.Refresh, text = Res.string.own_kept_check, enable = !state.working) { viewModel.checkNow() }
            ActionButton(icon = SimpIcons.Delete, text = Res.string.own_kept_remove_all) { viewModel.removeAll() }
        }
        EndOfModalBottomSheet()
    }
}

@Composable
private fun KeptRow(
    kept: KeptProgress,
    colors: SurfaceDarkColors,
    onRemove: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp)) {
        Column(modifier = Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(text = kept.list.title, style = typo().titleSmall, color = colors.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text = kept.summary(), style = typo().bodySmall, color = colors.subtitle)
        }
        IconButton(onClick = onRemove) {
            Icon(imageVector = SimpIcons.Delete, contentDescription = stringResource(Res.string.own_keep_remove), tint = colors.subtitle)
        }
    }
}
