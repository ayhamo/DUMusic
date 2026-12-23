package com.maxrave.simpmusic.fork.own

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
) {
    OwnSearchRows(query, type, navController)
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
