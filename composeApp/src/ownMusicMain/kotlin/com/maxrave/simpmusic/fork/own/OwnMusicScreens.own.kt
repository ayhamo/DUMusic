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
package com.maxrave.simpmusic.fork.own

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.maxrave.simpmusic.viewModel.SearchType
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.spotify_sync_youtube

@Composable
actual fun OwnMusicSettings() = OwnSourcesGroup()

@Composable
actual fun OwnLibraryRow(navController: NavController) = OwnLibraryEntry(navController)

@Composable
actual fun OwnLibraryPage(
    innerPadding: PaddingValues,
    navController: NavController,
) = OwnLibraryScreen(innerPadding, navController)

@Composable
actual fun OwnPage(
    key: String,
    innerPadding: PaddingValues,
    navController: NavController,
) = OwnPageView(key, innerPadding, navController)

@Composable
actual fun OwnHomeShelves(
    source: String,
    navController: NavController,
) = OwnHomeRows(source, navController)

@Composable
actual fun ownSourceNames(): List<Pair<String, String>> {
    val sources by koinViewModel<OwnSourcesViewModel>().sources.collectAsStateWithLifecycle()
    return sources.map { it.account.id to it.account.name }
}

@Composable
actual fun OwnSearchResults(
    query: String,
    type: SearchType,
    navController: NavController,
) = Column {
    // YouTube's results follow.
    if (OwnSearchRows(query, type, navController)) SearchHeading(Res.string.spotify_sync_youtube)
}

@Composable
actual fun ownSearchOnly(
    query: String,
    type: SearchType,
    top: Dp,
    navController: NavController,
): Boolean =
    OwnSearchRows(query, type, navController, Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = top, bottom = MINI_PLAYER))

@Composable
actual fun OwnSongMenuRows(
    songId: String,
    title: String,
    thumbnail: String?,
) = KeepSongRow(songId, title, thumbnail)

@Composable
actual fun OwnContinueOffer() = ContinueDialog()

/** Room for the bottom bar and the mini player, as the results list has. */
private val MINI_PLAYER = 150.dp

actual val ownMusicScreensModule: Module =
    module {
        includes(ownServerScreensModule)
        viewModel { OwnSourcesViewModel(get()) }
        viewModel { AddSourceViewModel(get(), get()) }
        viewModel { OwnLibraryViewModel(get(), get()) }
        viewModel { OwnPageViewModel(get(), get(), get(), get()) }
        viewModel { KeptViewModel(get(), get()) }
        viewModel { OwnHomeViewModel(get(), get()) }
        viewModel { OwnSearchViewModel(get(), get()) }
    }
