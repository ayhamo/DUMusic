/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.links

import androidx.compose.foundation.layout.PaddingValues
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.toRoute
import com.maxrave.simpmusic.ui.navigation.graph.screen
import kotlinx.serialization.Serializable
import org.koin.mp.KoinPlatform
import org.simpmusic.fork.spotifyapp.MusicLinks
import org.simpmusic.fork.spotifyapp.readMusicLink

/** A Spotify or Apple Music link that is being opened. */
@Serializable
data class MusicLinkDestination(
    val address: String,
)

/** Where a shared, tapped or pasted text leads if it holds such a link. Always null on iOS, which can't read them. */
fun musicLinkDestination(text: String): MusicLinkDestination? {
    val link = readMusicLink(text) ?: return null
    KoinPlatform.getKoin().getOrNull<MusicLinks>() ?: return null
    return MusicLinkDestination(link.address)
}

fun NavGraphBuilder.musicLinkScreen(
    innerPadding: PaddingValues,
    navController: NavController,
) {
    screen<MusicLinkDestination> { entry -> MusicLinkScreen(entry.toRoute(), innerPadding, navController) }
}
