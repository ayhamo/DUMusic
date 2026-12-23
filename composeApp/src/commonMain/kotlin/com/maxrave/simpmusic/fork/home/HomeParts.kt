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
package com.maxrave.simpmusic.fork.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.simpmusic.fork.OrderSheet
import com.maxrave.simpmusic.fork.own.OwnHomeShelves
import com.maxrave.simpmusic.fork.own.ownSourceNames
import com.maxrave.simpmusic.fork.spotify.MadeForYouShelf
import com.maxrave.simpmusic.ui.component.SettingItem
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.simpmusic.fork.spotifyapp.SpotifyOptions
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.fork_home_order
import simpmusic.composeapp.generated.resources.fork_home_order_info
import simpmusic.composeapp.generated.resources.spotify_made_for_you

/** Null until the settings have been read, so that nothing jumps on Home. */
@Composable
private fun homeOrder(sources: List<String>): List<String>? {
    val store = koinInject<DataStoreManager>()
    val saved by remember { store.getString(HomeOrder.PREF).map { it.orEmpty() } }.collectAsStateWithLifecycle(initialValue = null)
    return saved?.let { HomeOrder.of(it, sources) }
}

/** What stands above YouTube Music's shelves, or below them. [side] is the margin the caller hasn't left yet. */
@Composable
fun HomeParts(
    aboveYouTube: Boolean,
    side: Dp,
    navController: NavController,
) {
    val order = homeOrder(ownSourceNames().map { it.first }) ?: return
    val parts = if (aboveYouTube) order.takeWhile { it != HomeOrder.YOUTUBE } else order.dropWhile { it != HomeOrder.YOUTUBE }.drop(1)
    Column(Modifier.padding(horizontal = side)) {
        parts.forEach { part ->
            if (part == HomeOrder.SPOTIFY) MadeForYouShelf(navController, side = 0.dp) else OwnHomeShelves(part, navController)
        }
    }
}

/** Settings: which source comes first on Home. */
@Composable
fun HomeOrderItem() {
    val store = koinInject<DataStoreManager>()
    val options = koinInject<SpotifyOptions>()
    val scope = rememberCoroutineScope()
    val names = ownSourceNames().toMap()
    val order = homeOrder(names.keys.toList()) ?: return
    val mixes by options.mixes.collectAsStateWithLifecycle(initialValue = false)
    val shown = order.filter { it != HomeOrder.SPOTIFY || mixes }
    val spotify = "Spotify: " + stringResource(Res.string.spotify_made_for_you)
    val nameOf = { part: String ->
        when (part) {
            HomeOrder.YOUTUBE -> "YouTube Music"
            HomeOrder.SPOTIFY -> spotify
            else -> names[part].orEmpty()
        }
    }
    var open by rememberSaveable { mutableStateOf(false) }
    SettingItem(
        title = stringResource(Res.string.fork_home_order),
        subtitle = shown.joinToString(", ") { nameOf(it) },
        onClick = { open = true },
    )
    if (open) {
        OrderSheet(
            title = stringResource(Res.string.fork_home_order),
            info = stringResource(Res.string.fork_home_order_info),
            order = shown,
            id = { it },
            label = { nameOf(it) },
            onOrder = { moved -> scope.launch { store.putString(HomeOrder.PREF, HomeOrder.text(HomeOrder.with(order, moved))) } },
            onDismiss = { open = false },
        )
    }
}
