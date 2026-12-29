/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.own

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.simpmusic.fork.canvas.CanvasSheet
import com.maxrave.simpmusic.ui.component.ActionButton
import com.maxrave.simpmusic.ui.component.CenterLoadingBox
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.icon.PlaylistAdd
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.sources.model.SourceKey
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.create
import simpmusic.composeapp.generated.resources.own_playlist_add
import simpmusic.composeapp.generated.resources.own_playlist_new

/** The playlists on the song's own server, and a field for a new one that begins with this song. */
@Composable
internal fun OwnAddToPlaylistSheet(
    song: SourceKey,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
    viewModel: OwnAddToPlaylistViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    val finish by rememberUpdatedState(onDone)
    // Waits only after open(): the view model outlives the sheet, so its state may still say done from the song before.
    LaunchedEffect(song) {
        viewModel.open(song)
        viewModel.state.first { it.done }
        finish()
    }
    CanvasSheet(title = stringResource(Res.string.own_playlist_add), onDismiss = onDismiss) { colors ->
        LazyColumn(modifier = Modifier.imePadding()) {
            item(key = "new") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(text = stringResource(Res.string.own_playlist_new)) },
                        textStyle = typo().bodyMedium.copy(color = colors.content),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { viewModel.create(name, song) }, enabled = name.isNotBlank() && !state.loading) {
                        Text(text = stringResource(Res.string.create), style = typo().labelMedium)
                    }
                }
            }
            state.problem?.let { problem -> item(key = "problem") { OwnProblem(problem) { viewModel.open(song) } } }
            items(state.playlists, key = { it.key.toString() }) { playlist ->
                ActionButton(icon = SimpIcons.PlaylistAdd, text = null, textString = playlist.name, enable = !state.loading) {
                    viewModel.add(playlist.key, song)
                }
            }
            if (state.loading) item(key = "loading") { CenterLoadingBox(Modifier.fillMaxWidth().padding(24.dp)) }
            item(key = "end") { EndOfModalBottomSheet() }
        }
    }
}
