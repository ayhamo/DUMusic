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
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.domain.fork.ForkPrefs
import com.maxrave.simpmusic.fork.ForkSwitchItem
import com.maxrave.simpmusic.fork.canvas.CanvasSheet
import com.maxrave.simpmusic.ui.component.ActionButton
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.component.SettingGroup
import com.maxrave.simpmusic.ui.component.SettingItem
import com.maxrave.simpmusic.ui.icon.Delete
import com.maxrave.simpmusic.fork.home.HomeOrderItem
import com.maxrave.simpmusic.ui.icon.Edit
import com.maxrave.simpmusic.ui.icon.Refresh
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.ownmusic.SourceState
import org.simpmusic.fork.sources.SourceKind
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.edit
import simpmusic.composeapp.generated.resources.own_add_source
import simpmusic.composeapp.generated.resources.own_add_source_info
import simpmusic.composeapp.generated.resources.own_check
import simpmusic.composeapp.generated.resources.own_check_good
import simpmusic.composeapp.generated.resources.own_history
import simpmusic.composeapp.generated.resources.own_history_info
import simpmusic.composeapp.generated.resources.own_listing
import simpmusic.composeapp.generated.resources.own_look_again
import simpmusic.composeapp.generated.resources.own_music
import simpmusic.composeapp.generated.resources.own_remove
import simpmusic.composeapp.generated.resources.own_remove_ask
import simpmusic.composeapp.generated.resources.own_remove_info
import simpmusic.composeapp.generated.resources.own_scanning
import simpmusic.composeapp.generated.resources.own_sign_in_again
import simpmusic.composeapp.generated.resources.own_skipped_folders

/** One row for each source, and the one that adds another. */
@Composable
internal fun OwnSourcesGroup(viewModel: OwnSourcesViewModel = koinViewModel()) {
    val sources by viewModel.sources.collectAsStateWithLifecycle()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }

    SettingGroup(title = stringResource(Res.string.own_music)) {
        sources.forEach { state ->
            SettingItem(
                title = state.account.name,
                subtitle = state.summary(),
                onClick = { openId = state.account.id },
            )
        }
        SettingItem(
            title = stringResource(Res.string.own_add_source),
            subtitle = stringResource(Res.string.own_add_source_info),
            onClick = { adding = true },
        )
        HomeOrderItem()
        if (sources.isNotEmpty()) {
            ForkSwitchItem(
                key = ForkPrefs.OWN_IN_YOUTUBE_HISTORY,
                title = stringResource(Res.string.own_history),
                subtitle = stringResource(Res.string.own_history_info),
            )
        }
        if (sources.any { it.account.kind != SourceKind.Device }) {
            KeptSettings()
            OwnPlaySettings(hasServerQueue = sources.any { it.source?.queue != null })
        }
    }

    sources.find { it.account.id == openId }?.let { state ->
        SourceSheet(
            state = state,
            viewModel = viewModel,
            onEdit = {
                openId = null
                editId = state.account.id
            },
            onDismiss = { openId = null },
        )
    }
    val edited = sources.find { it.account.id == editId }?.account
    if (adding || edited != null) {
        AddSourceSheet(
            account = edited,
            onDismiss = {
                adding = false
                editId = null
            },
        )
    }
}

/** What can be done with one source. */
@Composable
private fun SourceSheet(
    state: SourceState,
    viewModel: OwnSourcesViewModel,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val answered by viewModel.answers.collectAsStateWithLifecycle()
    val id = state.account.id
    var removing by remember { mutableStateOf(false) }
    if (removing) {
        OwnConfirm(
            title = stringResource(Res.string.own_remove_ask, state.account.name),
            text = stringResource(Res.string.own_remove_info),
            action = stringResource(Res.string.own_remove),
            onDismiss = { removing = false },
        ) {
            viewModel.remove(id)
            onDismiss()
        }
    }
    CanvasSheet(title = state.account.name, onDismiss = onDismiss) { colors ->
        Column {
            Text(
                text = if (answered == id && state.problem == null) stringResource(Res.string.own_check_good) else state.summary(),
                style = typo().bodyMedium,
                color = colors.subtitle,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            if (state.source?.scan != null) {
                ActionButton(icon = SimpIcons.Refresh, text = Res.string.own_look_again, enable = !state.scanning) { viewModel.lookAgain(id) }
            } else if (state.source != null) {
                ActionButton(icon = SimpIcons.Refresh, text = Res.string.own_check) { viewModel.check(id) }
            }
            ActionButton(icon = SimpIcons.Edit, text = Res.string.edit, onClick = onEdit)
            ActionButton(icon = SimpIcons.Delete, text = Res.string.own_remove) { removing = true }
            EndOfModalBottomSheet()
        }
    }
}

@Composable
private fun SourceState.summary(): String {
    val problem = problem
    return when {
        needsLogin -> stringResource(Res.string.own_sign_in_again)
        scanning && scanTotal > 0 -> stringResource(Res.string.own_scanning, scanned, scanTotal)
        scanning -> stringResource(Res.string.own_listing)
        problem != null -> problem
        skippedFolders > 0 -> stringResource(Res.string.own_skipped_folders, skippedFolders)
        account.kind == SourceKind.Device && account.folders.isNotEmpty() -> account.folders.joinToString(", ")
        account.address.isNotEmpty() -> "${account.kind.label()} · ${account.address}"
        else -> account.kind.label()
    }
}
