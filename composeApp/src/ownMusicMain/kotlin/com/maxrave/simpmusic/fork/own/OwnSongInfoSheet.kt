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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.simpmusic.fork.canvas.CanvasSheet
import com.maxrave.simpmusic.ui.component.CenterLoadingBox
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.icon.Star
import com.maxrave.simpmusic.ui.icon.StarBorder
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.sources.model.FileFacts
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.album
import simpmusic.composeapp.generated.resources.artist
import simpmusic.composeapp.generated.resources.genre
import simpmusic.composeapp.generated.resources.own_info
import simpmusic.composeapp.generated.resources.own_info_file
import simpmusic.composeapp.generated.resources.own_info_plays
import simpmusic.composeapp.generated.resources.own_info_rating
import simpmusic.composeapp.generated.resources.own_info_source
import simpmusic.composeapp.generated.resources.own_info_year
import simpmusic.composeapp.generated.resources.own_rate
import simpmusic.composeapp.generated.resources.title
import java.util.Locale

/** What the source knows about a song: rating, plays and its file. What it doesn't say isn't shown. */
@Composable
internal fun OwnSongInfoSheet(
    key: SourceKey,
    onDismiss: () -> Unit,
    viewModel: OwnSongInfoViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(key) { viewModel.open(key) }
    CanvasSheet(title = stringResource(Res.string.own_info), onDismiss = onDismiss) { colors ->
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            val song = state.song
            val problem = state.problem
            when {
                problem != null -> OwnProblem(problem) { viewModel.open(key) }
                song == null -> CenterLoadingBox(Modifier.fillMaxWidth().padding(24.dp))
                else -> {
                    song.facts(state.source).forEach { (label, value) ->
                        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                            Text(text = label, style = typo().bodyMedium, color = colors.subtitle, modifier = Modifier.width(110.dp))
                            Text(text = value, style = typo().bodyMedium, color = colors.content)
                        }
                    }
                    song.rating?.let { rating ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 20.dp)) {
                            Text(
                                text = stringResource(Res.string.own_info_rating),
                                style = typo().bodyMedium,
                                color = colors.subtitle,
                                modifier = Modifier.width(98.dp),
                            )
                            for (star in 1..5) {
                                IconButton(onClick = { viewModel.rate(star) }, enabled = state.canRate) {
                                    Icon(
                                        imageVector = if (star <= rating) SimpIcons.Star else SimpIcons.StarBorder,
                                        contentDescription = stringResource(Res.string.own_rate, star),
                                        tint = colors.content,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            EndOfModalBottomSheet()
        }
    }
}

@Composable
private fun SourceSong.facts(source: String): List<Pair<String, String>> =
    listOf(
        stringResource(Res.string.title) to title,
        stringResource(Res.string.artist) to artists.joinToString(", ") { it.name },
        stringResource(Res.string.album) to album,
        stringResource(Res.string.own_info_year) to year?.toString(),
        stringResource(Res.string.genre) to genres.joinToString(", "),
        stringResource(Res.string.own_info_plays) to playCount?.toString(),
        stringResource(Res.string.own_info_file) to file.inWords(),
        stringResource(Res.string.own_info_source) to source,
    ).mapNotNull { (label, value) -> if (value.isNullOrBlank()) null else label to value }

/** `FLAC · 24 bit · 96 kHz · 2900 kbit/s · 81.4 MB` */
private fun FileFacts.inWords(): String =
    listOfNotNull(
        extension?.uppercase(Locale.ROOT),
        bitDepth?.takeIf { it > 0 }?.let { "$it bit" },
        sampleRate?.takeIf { it > 0 }?.let { "${(it / 1000.0).toString().removeSuffix(".0")} kHz" },
        bitRate?.takeIf { it > 0 }?.let { "$it kbit/s" },
        sizeBytes?.takeIf { it > 0 }?.let { "%.1f MB".format(Locale.ROOT, it / 1_000_000.0) },
    ).joinToString(" · ")
