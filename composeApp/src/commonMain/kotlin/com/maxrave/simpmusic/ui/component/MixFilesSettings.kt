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
package com.maxrave.simpmusic.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eygraber.uri.toKmpUri
import com.maxrave.domain.fork.MixImport
import com.maxrave.simpmusic.expect.ui.filePickerResult
import com.maxrave.simpmusic.expect.ui.fileSaverResult
import com.maxrave.simpmusic.ui.theme.typo
import com.maxrave.simpmusic.viewModel.MixFilesViewModel
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.mix_files
import simpmusic.composeapp.generated.resources.mix_files_export
import simpmusic.composeapp.generated.resources.mix_files_export_description
import simpmusic.composeapp.generated.resources.mix_files_import
import simpmusic.composeapp.generated.resources.mix_files_import_description
import simpmusic.composeapp.generated.resources.mix_files_keep
import simpmusic.composeapp.generated.resources.mix_files_new
import simpmusic.composeapp.generated.resources.mix_files_play
import simpmusic.composeapp.generated.resources.mix_files_replace
import simpmusic.composeapp.generated.resources.mix_files_replace_question
import simpmusic.composeapp.generated.resources.mix_files_same
import simpmusic.composeapp.generated.resources.ok

/** Settings: import and export of the saved transitions. */
@Composable
fun MixFilesSettings(viewModel: MixFilesViewModel = koinViewModel()) {
    val imported by viewModel.imported.collectAsStateWithLifecycle()
    val import = filePickerResult { it?.let { uri -> viewModel.import(uri.toKmpUri()) } }
    val export = fileSaverResult("mixes.json", "application/json") { it?.let { uri -> viewModel.export(uri.toKmpUri()) } }
    SettingItem(
        title = stringResource(Res.string.mix_files_import),
        subtitle = stringResource(Res.string.mix_files_import_description),
        smallSubtitle = true,
        onClick = { import.launch() },
    )
    SettingItem(
        title = stringResource(Res.string.mix_files_export),
        subtitle = stringResource(Res.string.mix_files_export_description),
        smallSubtitle = true,
        onClick = { export.launch() },
    )
    imported?.let { ImportedDialog(it, viewModel) }
}

@Composable
private fun ImportedDialog(
    imported: MixFilesViewModel.Imported,
    viewModel: MixFilesViewModel,
) {
    val file = imported.file
    val asking = file.refused == null && !imported.saved
    AlertDialog(
        onDismissRequest = viewModel::close,
        title = { Text(file.name ?: stringResource(Res.string.mix_files), style = typo().titleMedium) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (line in lines(file, asking)) Text(line, style = typo().bodyMedium)
            }
        },
        confirmButton = {
            if (asking) {
                TextButton(onClick = { viewModel.save(file, replace = true) }) { Text(stringResource(Res.string.mix_files_replace)) }
            } else if (file.songs.isNotEmpty()) {
                TextButton(onClick = {
                    viewModel.play(file)
                    viewModel.close()
                }) { Text(stringResource(Res.string.mix_files_play)) }
            }
        },
        dismissButton = {
            if (asking) {
                TextButton(onClick = { viewModel.save(file, replace = false) }) { Text(stringResource(Res.string.mix_files_keep)) }
            } else {
                TextButton(onClick = viewModel::close) { Text(stringResource(Res.string.ok)) }
            }
        },
    )
}

@Composable
private fun lines(
    file: MixImport,
    asking: Boolean,
): List<String> {
    file.refused?.let { return listOf(it) }
    val counts = listOf(stringResource(Res.string.mix_files_new, file.new), stringResource(Res.string.mix_files_same, file.same))
    val changes = if (asking) listOf(stringResource(Res.string.mix_files_replace_question)) + file.changes else emptyList()
    return counts + changes + file.notes
}
