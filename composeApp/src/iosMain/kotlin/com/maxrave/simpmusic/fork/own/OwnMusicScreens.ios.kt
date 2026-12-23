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
package com.maxrave.simpmusic.fork.own

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.navigation.NavController
import com.maxrave.simpmusic.viewModel.SearchType
import org.koin.core.module.Module
import org.koin.dsl.module

@Composable
actual fun OwnMusicSettings() = Unit

@Composable
actual fun OwnLibraryRow(navController: NavController) = Unit

@Composable
actual fun OwnLibraryPage(
    innerPadding: PaddingValues,
    navController: NavController,
) = Unit

@Composable
actual fun OwnPage(
    key: String,
    innerPadding: PaddingValues,
    navController: NavController,
) = Unit

@Composable
actual fun OwnHomeShelves(
    source: String,
    navController: NavController,
) = Unit

@Composable
actual fun ownSourceNames(): List<Pair<String, String>> = emptyList()

@Composable
actual fun OwnSearchResults(
    query: String,
    type: SearchType,
    navController: NavController,
) = Unit

@Composable
actual fun ownSearchOnly(
    query: String,
    type: SearchType,
    top: Dp,
    navController: NavController,
): Boolean = false

@Composable
actual fun OwnSongMenuRows(
    songId: String,
    title: String,
    thumbnail: String?,
) = Unit

@Composable
actual fun OwnContinueOffer() = Unit

actual val ownMusicScreensModule: Module = module {}
