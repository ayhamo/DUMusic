package com.maxrave.simpmusic.fork.own

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.navigation.NavController
import com.maxrave.simpmusic.viewModel.SearchType
import kotlinx.serialization.Serializable
import org.koin.core.module.Module

/*
 * Where the shared screens reach the user's own music. Android and the PC fill these in (source set
 * ownMusicMain); on iOS, which has no such sources, they are empty. Without a source they show nothing,
 * apart from the row in Settings that adds one.
 */

@Serializable
data object OwnLibraryDestination

/** An album, artist, playlist or genre, by its `own:…` [key]. */
@Serializable
data class OwnPageDestination(
    val key: String,
)

/** Settings, "Your music": the sources, and adding one. */
@Composable
expect fun OwnMusicSettings()

/** Library: the row that opens the user's own library. */
@Composable
expect fun OwnLibraryRow(navController: NavController)

@Composable
expect fun OwnLibraryPage(
    innerPadding: PaddingValues,
    navController: NavController,
)

@Composable
expect fun OwnPage(
    key: String,
    innerPadding: PaddingValues,
    navController: NavController,
)

/** Home: rows with the albums of the user's sources. */
@Composable
expect fun OwnHomeShelves(
    source: String,
    navController: NavController,
)

/** Id and name of each source the user added. */
@Composable
expect fun ownSourceNames(): List<Pair<String, String>>

/** Search: what the user's sources have, above YouTube's results. */
@Composable
expect fun OwnSearchResults(
    query: String,
    type: SearchType,
    navController: NavController,
)

/** Search without results from YouTube: the user's own fill the page. False when there are none either. */
@Composable
expect fun ownSearchOnly(
    query: String,
    type: SearchType,
    top: Dp,
    navController: NavController,
): Boolean

/** Rows only an own song has in its menu. */
@Composable
expect fun OwnSongMenuRows(
    songId: String,
    title: String,
    thumbnail: String?,
)

/** Over every screen: asks whether to go on with the queue another device saved on the user's server. */
@Composable
expect fun OwnContinueOffer()

expect val ownMusicScreensModule: Module
