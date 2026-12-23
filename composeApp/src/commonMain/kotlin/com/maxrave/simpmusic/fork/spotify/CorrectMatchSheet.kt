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
// Written for MusicFork in 2026 with code from SimpMusic.
package com.maxrave.simpmusic.fork.spotify

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.simpmusic.fork.canvas.CanvasSheet
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.component.SongFullWidthItems
import com.maxrave.simpmusic.ui.component.SurfaceDarkColors
import com.maxrave.simpmusic.ui.icon.Block
import com.maxrave.simpmusic.ui.icon.Check
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.spotifyapp.SpotifyLists
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.search
import simpmusic.composeapp.generated.resources.spotify_correct_info
import simpmusic.composeapp.generated.resources.spotify_correct_title
import simpmusic.composeapp.generated.resources.spotify_not_on_youtube

class CorrectMatchViewModel(
    private val lists: SpotifyLists,
) : ViewModel() {
    private val _songs = MutableStateFlow<Loaded<List<Track>>>(Loaded.Loading)
    internal val songs: StateFlow<Loaded<List<Track>>> = _songs
    private var asking: Job? = null

    fun suggest(key: String) = ask { lists.suggestions(key) }

    fun search(query: String) = ask { lists.search(query) }

    private fun ask(songs: suspend () -> List<Track>) {
        asking?.cancel()
        _songs.value = Loaded.Loading
        asking = viewModelScope.launch { _songs.value = load(songs) }
    }

    /** Tells [onChosen] once it is saved. */
    fun choose(
        key: String,
        track: Track?,
        onChosen: () -> Unit,
    ) = viewModelScope.launch {
        when (val saved = load { lists.correct(key, track) }) {
            is Loaded.Failed -> _songs.value = saved
            else -> onChosen()
        }
    }
}

/** Lets the user say which YouTube Music song a Spotify song is: one of the search's results, another, or none. */
@Composable
internal fun CorrectMatchSheet(
    key: String,
    title: String,
    artists: String,
    chosenId: String?,
    onChosen: (Track?) -> Unit,
    onDismiss: () -> Unit,
    viewModel: CorrectMatchViewModel = koinViewModel(),
) {
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    var query by remember(key) { mutableStateOf("$title $artists") }
    LaunchedEffect(key) { viewModel.suggest(key) }

    fun choose(track: Track?) {
        viewModel.choose(key, track) {
            onChosen(track)
            onDismiss()
        }
    }

    CanvasSheet(title = stringResource(Res.string.spotify_correct_title), onDismiss = onDismiss) { colors ->
        Text(
            text = stringResource(Res.string.spotify_correct_info, title, artists),
            style = typo().bodySmall,
            color = colors.subtitle,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(text = stringResource(Res.string.search), color = LocalContentColor.current) },
            textStyle = typo().bodyMedium.copy(color = colors.content),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) viewModel.search(query) }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        )
        LazyColumn(Modifier.heightIn(max = 480.dp)) {
            when (val state = songs) {
                Loaded.Loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp)) }
                is Loaded.Failed ->
                    item { Text(text = troubleText(state.kind), style = typo().bodySmall, color = colors.subtitle, modifier = Modifier.padding(20.dp)) }
                is Loaded.Here ->
                    items(state.value, key = { it.videoId }) { track ->
                        SongFullWidthItems(
                            track = track,
                            isPlaying = false,
                            modifier = Modifier.fillMaxWidth(),
                            onClickListener = { choose(track) },
                            rightView = { if (track.videoId == chosenId) Icon(SimpIcons.Check, null, tint = colors.content) },
                        )
                    }
            }
            item(key = "none") { NotOnYouTubeRow(colors) { choose(null) } }
            item(key = "end") { EndOfModalBottomSheet() }
        }
    }
}

@Composable
private fun NotOnYouTubeRow(
    colors: SurfaceDarkColors,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 23.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = SimpIcons.Block, contentDescription = null, tint = colors.subtitle, modifier = Modifier.size(24.dp))
        Text(
            text = stringResource(Res.string.spotify_not_on_youtube),
            style = typo().titleSmall,
            color = colors.content,
            modifier = Modifier.padding(start = 24.dp),
        )
    }
}
