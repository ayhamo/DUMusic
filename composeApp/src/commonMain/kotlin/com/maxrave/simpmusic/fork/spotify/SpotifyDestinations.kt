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
package com.maxrave.simpmusic.fork.spotify

import androidx.compose.foundation.layout.PaddingValues
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.toRoute
import com.maxrave.simpmusic.ui.navigation.graph.screen
import kotlinx.serialization.Serializable

/** All of the user's Spotify playlists. */
@Serializable
data object SpotifyListsDestination

/** One playlist, Liked Songs or a mix. */
@Serializable
data class SpotifyListDestination(
    val id: String,
    val name: String,
)

/** Import of the listening history. */
@Serializable
data object SpotifyHistoryDestination

/** Two-way sync. */
@Serializable
data object SpotifySyncDestination

fun NavGraphBuilder.spotifyScreens(
    innerPadding: PaddingValues,
    navController: NavController,
) {
    screen<SpotifyListsDestination> { SpotifyListsScreen(innerPadding, navController) }
    screen<SpotifyListDestination> { entry -> SpotifyListScreen(entry.toRoute(), innerPadding, navController) }
    screen<SpotifyHistoryDestination> { SpotifyHistoryScreen(innerPadding, navController) }
    screen<SpotifySyncDestination> { SpotifySyncScreen(innerPadding, navController) }
}
