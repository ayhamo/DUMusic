/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.links

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.maxrave.simpmusic.fork.spotify.MessagePage
import com.maxrave.simpmusic.fork.spotify.SpotifyListDestination
import com.maxrave.simpmusic.fork.spotify.SpotifyPage
import com.maxrave.simpmusic.fork.spotify.TroublePage
import com.maxrave.simpmusic.ui.component.CenterLoadingBox
import com.maxrave.simpmusic.ui.navigation.destination.list.AlbumDestination
import com.maxrave.simpmusic.ui.navigation.destination.list.ArtistDestination
import com.maxrave.simpmusic.viewModel.SharedViewModel
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.simpmusic.fork.spotifyapp.LinkTarget
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.link_missing
import simpmusic.composeapp.generated.resources.link_not_found
import simpmusic.composeapp.generated.resources.link_opening
import simpmusic.composeapp.generated.resources.this_link_is_not_supported

/** Shown while a link is looked up. Then what it leads to takes this page's place, or a message says why nothing does. */
@Composable
internal fun MusicLinkScreen(
    destination: MusicLinkDestination,
    innerPadding: PaddingValues,
    navController: NavController,
    viewModel: MusicLinkViewModel = koinViewModel(key = destination.address) { parametersOf(destination) },
    sharedViewModel: SharedViewModel = koinInject(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val target = state.target

    LaunchedEffect(target) {
        fun replaceWith(page: Any) = navController.navigate(page) { popUpTo<MusicLinkDestination> { inclusive = true } }
        when (target) {
            is LinkTarget.Song -> {
                sharedViewModel.loadSharedMediaItem(target.videoId)
                navController.popBackStack()
            }
            is LinkTarget.Album -> replaceWith(AlbumDestination(browseId = target.browseId))
            is LinkTarget.Artist -> replaceWith(ArtistDestination(channelId = target.channelId))
            is LinkTarget.Songs -> replaceWith(SpotifyListDestination(id = target.link.address, name = target.name, isLink = true))
            is LinkTarget.NotFound, LinkTarget.Missing, LinkTarget.Unsupported, null -> Unit
        }
    }

    SpotifyPage(
        title = stringResource(Res.string.link_opening),
        innerPadding = innerPadding,
        onBack = { navController.navigateUp() },
    ) {
        val trouble = state.trouble
        when {
            trouble != null -> TroublePage(trouble, viewModel::open)
            target is LinkTarget.NotFound -> MessagePage(stringResource(Res.string.link_not_found, target.name))
            target == LinkTarget.Missing -> MessagePage(stringResource(Res.string.link_missing))
            target == LinkTarget.Unsupported -> MessagePage(stringResource(Res.string.this_link_is_not_supported))
            else -> CenterLoadingBox(Modifier.fillMaxSize())
        }
    }
}
