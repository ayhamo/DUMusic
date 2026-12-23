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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.simpmusic.fork.canvas.CanvasSheet
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.component.SurfaceDarkColors
import com.maxrave.simpmusic.ui.icon.Close
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.account.SourceAccount
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.own_add_folder
import simpmusic.composeapp.generated.resources.own_add_source
import simpmusic.composeapp.generated.resources.own_address
import simpmusic.composeapp.generated.resources.own_folders
import simpmusic.composeapp.generated.resources.own_kind_device
import simpmusic.composeapp.generated.resources.own_kind_navidrome
import simpmusic.composeapp.generated.resources.own_kind_smb
import simpmusic.composeapp.generated.resources.own_kind_webdav
import simpmusic.composeapp.generated.resources.own_name
import simpmusic.composeapp.generated.resources.own_no_folders
import simpmusic.composeapp.generated.resources.own_password_again
import simpmusic.composeapp.generated.resources.own_permission
import simpmusic.composeapp.generated.resources.own_plex_none
import simpmusic.composeapp.generated.resources.own_plex_pick
import simpmusic.composeapp.generated.resources.own_plex_sign_in
import simpmusic.composeapp.generated.resources.own_plex_waiting
import simpmusic.composeapp.generated.resources.own_try_and_add
import simpmusic.composeapp.generated.resources.own_try_and_save
import simpmusic.composeapp.generated.resources.own_user
import simpmusic.composeapp.generated.resources.password

/** Adds a source, or changes [account]: first its kind, then what that kind needs. */
@Composable
internal fun AddSourceSheet(
    account: SourceAccount?,
    onDismiss: () -> Unit,
    viewModel: AddSourceViewModel = koinViewModel(),
) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val device = rememberDeviceMusic()
    val close = {
        viewModel.close()
        onDismiss()
    }
    LaunchedEffect(account?.id) { viewModel.open(account) }
    LaunchedEffect(form.done) { if (form.done) close() }

    CanvasSheet(title = account?.name ?: stringResource(Res.string.own_add_source), onDismiss = close) { colors ->
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).imePadding()) {
            when (form.kind) {
                null -> if (account == null) KindList(colors) { kind, name -> viewModel.choose(kind, name, device.startFolders.orEmpty()) }
                SourceKind.Device -> DeviceForm(form, viewModel, device, colors)
                SourceKind.Plex -> PlexForm(form, viewModel, colors)
                else -> ServerForm(form, viewModel, colors)
            }
            form.problem?.let {
                Text(
                    text = it,
                    style = typo().bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
            EndOfModalBottomSheet()
        }
    }
}

@Composable
private fun KindList(
    colors: SurfaceDarkColors,
    onChoose: (SourceKind, String) -> Unit,
) {
    SourceKind.entries.forEach { kind ->
        val label = kind.label()
        TextRow(label, colors) { onChoose(kind, if (kind == SourceKind.Device) label else "") }
    }
}

@Composable
private fun DeviceForm(
    form: SourceForm,
    viewModel: AddSourceViewModel,
    device: DeviceMusic,
    colors: SurfaceDarkColors,
) {
    val noPermission = stringResource(Res.string.own_permission)
    val noFolders = stringResource(Res.string.own_no_folders)
    Field(form.name, stringResource(Res.string.own_name), colors) { name -> viewModel.edit { it.copy(name = name) } }
    if (device.startFolders != null) {
        Text(
            text = stringResource(Res.string.own_folders),
            style = typo().titleSmall,
            color = colors.content,
            modifier = Modifier.padding(start = 20.dp, top = 8.dp),
        )
        form.folders.forEach { folder ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp)) {
                Text(text = folder, style = typo().bodyMedium, color = colors.subtitle, modifier = Modifier.weight(1f))
                IconButton(onClick = { viewModel.edit { it.copy(folders = it.folders - folder) } }) {
                    Icon(imageVector = SimpIcons.Close, contentDescription = null, tint = colors.subtitle)
                }
            }
        }
        TextRow(stringResource(Res.string.own_add_folder), colors) {
            device.chooseFolder { folder -> viewModel.edit { it.copy(folders = (it.folders + folder).distinct()) } }
        }
    }
    SaveButton(form) {
        if (device.startFolders != null && form.folders.isEmpty()) {
            viewModel.save(problemWithout = noFolders)
        } else {
            device.askPermission { granted -> viewModel.save(problemWithout = noPermission.takeUnless { granted }) }
        }
    }
}

@Composable
private fun ServerForm(
    form: SourceForm,
    viewModel: AddSourceViewModel,
    colors: SurfaceDarkColors,
) {
    Field(form.name, stringResource(Res.string.own_name), colors) { name -> viewModel.edit { it.copy(name = name) } }
    Field(form.address, stringResource(Res.string.own_address), colors, example = form.kind?.example(), type = KeyboardType.Uri) { address ->
        viewModel.edit { it.copy(address = address) }
    }
    Field(form.username, stringResource(Res.string.own_user), colors) { user -> viewModel.edit { it.copy(username = user) } }
    val passwordLabel = if (form.replaces == null) Res.string.password else Res.string.own_password_again
    Field(form.password, stringResource(passwordLabel), colors, type = KeyboardType.Password) { password ->
        viewModel.edit { it.copy(password = password) }
    }
    SaveButton(form, enabled = form.address.isNotBlank()) { viewModel.save() }
}

/** Plex wants its users to sign in on its own page, so there is no password here. */
@Composable
private fun PlexForm(
    form: SourceForm,
    viewModel: AddSourceViewModel,
    colors: SurfaceDarkColors,
) {
    val browser = LocalUriHandler.current
    val servers = form.plexServers
    Field(form.name, stringResource(Res.string.own_name), colors) { name -> viewModel.edit { it.copy(name = name) } }
    when {
        form.waitingForPlex -> Note(stringResource(Res.string.own_plex_waiting), colors)
        servers == null -> Unit
        servers.isEmpty() -> Note(stringResource(Res.string.own_plex_none), colors)
        else -> {
            Note(stringResource(Res.string.own_plex_pick), colors)
            servers.forEach { server -> TextRow(server.name, colors) { if (!form.busy) viewModel.choosePlexServer(server) } }
        }
    }
    if (form.busy) {
        Waiting()
    } else if (servers.isNullOrEmpty()) {
        TextButton(onClick = { viewModel.signInToPlex(browser::openUri) }, modifier = Modifier.padding(horizontal = 12.dp)) {
            Text(text = stringResource(Res.string.own_plex_sign_in), style = typo().labelMedium)
        }
    }
}

@Composable
private fun SaveButton(
    form: SourceForm,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    if (form.busy) return Waiting()
    TextButton(onClick = onClick, enabled = enabled && form.name.isNotBlank(), modifier = Modifier.padding(horizontal = 12.dp)) {
        Text(
            text = stringResource(if (form.replaces == null) Res.string.own_try_and_add else Res.string.own_try_and_save),
            style = typo().labelMedium,
        )
    }
}

@Composable
private fun Waiting() = CircularProgressIndicator(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp).size(24.dp), strokeWidth = 2.dp)

@Composable
private fun Note(
    text: String,
    colors: SurfaceDarkColors,
) = Text(text = text, style = typo().bodyMedium, color = colors.subtitle, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))

@Composable
private fun TextRow(
    text: String,
    colors: SurfaceDarkColors,
    onClick: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.Start,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Text(text = text, style = typo().titleSmall, color = colors.content)
    }
}

@Composable
private fun Field(
    value: String,
    label: String,
    colors: SurfaceDarkColors,
    example: String? = null,
    type: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(text = label, color = LocalContentColor.current) },
        placeholder = example?.let { { Text(text = it, color = colors.disabled) } },
        textStyle = typo().bodyMedium.copy(color = colors.content),
        singleLine = true,
        visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
    )
}

@Composable
internal fun SourceKind.label(): String =
    when (this) {
        SourceKind.Device -> stringResource(Res.string.own_kind_device)
        SourceKind.WebDav -> stringResource(Res.string.own_kind_webdav)
        SourceKind.Smb -> stringResource(Res.string.own_kind_smb)
        SourceKind.Navidrome -> stringResource(Res.string.own_kind_navidrome)
        SourceKind.Jellyfin -> "Jellyfin"
        SourceKind.Emby -> "Emby"
        SourceKind.Plex -> "Plex"
    }

private fun SourceKind.example(): String =
    when (this) {
        SourceKind.Smb -> "smb://server/share/folder"
        SourceKind.WebDav -> "https://server/dav/music"
        else -> "https://music.example.org"
    }
