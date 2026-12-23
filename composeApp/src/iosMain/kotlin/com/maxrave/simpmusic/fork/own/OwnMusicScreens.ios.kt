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
