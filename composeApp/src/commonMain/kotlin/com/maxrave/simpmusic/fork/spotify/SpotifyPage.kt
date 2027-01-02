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
// Written for DUMusic in 2026 with code from SimpMusic.
package com.maxrave.simpmusic.fork.spotify

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.maxrave.simpmusic.extension.copy
import com.maxrave.simpmusic.extension.ultraThinBarStyle
import com.maxrave.simpmusic.ui.component.RippleIconButton
import com.maxrave.simpmusic.ui.icon.ArrowBackIosNew
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import org.jetbrains.compose.resources.stringResource
import org.simpmusic.fork.spotifyapp.SpotifyTrouble
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.retry
import simpmusic.composeapp.generated.resources.spotify_trouble_offline
import simpmusic.composeapp.generated.resources.spotify_trouble_cut
import simpmusic.composeapp.generated.resources.spotify_trouble_other
import simpmusic.composeapp.generated.resources.spotify_trouble_signed_out
import simpmusic.composeapp.generated.resources.spotify_trouble_too_many

/** A page with SimpMusic's blurred top bar. [content] scrolls under it and pads itself with what it is given. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpotifyPage(
    title: String,
    subtitle: String? = null,
    innerPadding: PaddingValues,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val hazeState = rememberHazeState()
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().hazeSource(hazeState)) {
            content(innerPadding.copy(top = innerPadding.calculateTopPadding() + 64.dp))
        }
        TopAppBar(
            title = {
                Column {
                    Text(text = title, style = typo().titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = typo().bodySmall,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            navigationIcon = {
                Box(Modifier.padding(horizontal = 5.dp)) {
                    RippleIconButton(SimpIcons.ArrowBackIosNew, Modifier.size(32.dp), true, tint = MaterialTheme.colorScheme.onBackground, onClick = onBack)
                }
            },
            actions = actions,
            modifier = Modifier.hazeBlur(HazeInput.Sources(hazeState), ultraThinBarStyle()),
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        )
    }
}

/** What went wrong, in the middle of the page, with a button to try again. */
@Composable
internal fun TroublePage(
    kind: SpotifyTrouble.Kind,
    onRetry: () -> Unit,
) {
    MessagePage(troubleText(kind)) {
        Button(onClick = onRetry) { Text(text = stringResource(Res.string.retry), color = LocalContentColor.current) }
    }
}

@Composable
internal fun MessagePage(
    text: String,
    below: @Composable () -> Unit = {},
) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = text, style = typo().bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 16.dp))
            below()
        }
    }
}

@Composable
internal fun troubleText(kind: SpotifyTrouble.Kind): String =
    stringResource(
        when (kind) {
            SpotifyTrouble.Kind.SignedOut -> Res.string.spotify_trouble_signed_out
            SpotifyTrouble.Kind.TooManyRequests -> Res.string.spotify_trouble_too_many
            SpotifyTrouble.Kind.Offline -> Res.string.spotify_trouble_offline
            SpotifyTrouble.Kind.CutShort -> Res.string.spotify_trouble_cut
            SpotifyTrouble.Kind.Other -> Res.string.spotify_trouble_other
        },
    )
