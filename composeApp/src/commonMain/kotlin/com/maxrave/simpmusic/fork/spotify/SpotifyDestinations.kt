/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
    /** [id] is the address of a public link, which may also be Apple Music's. */
    val isLink: Boolean = false,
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
