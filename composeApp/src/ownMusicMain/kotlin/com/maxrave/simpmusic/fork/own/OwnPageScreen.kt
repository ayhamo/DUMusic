package com.maxrave.simpmusic.fork.own

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.maxrave.simpmusic.expect.ui.DesktopMiniPlayerClearance
import com.maxrave.simpmusic.expect.ui.VerticalScrollBar
import com.maxrave.simpmusic.ui.component.CenterLoadingBox
import com.maxrave.simpmusic.ui.component.EndOfPage
import com.maxrave.simpmusic.ui.component.rememberHolderPainter
import com.maxrave.simpmusic.ui.icon.PlayCircle
import com.maxrave.simpmusic.ui.icon.Shuffle
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.ownmusic.OwnItem
import org.simpmusic.fork.ownmusic.OwnPage
import org.simpmusic.fork.ownmusic.ownCoverText
import org.simpmusic.fork.sources.model.ItemKind
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.play_all
import simpmusic.composeapp.generated.resources.shuffle

/** The page of an album, artist, playlist or genre of the user's own. */
@Composable
internal fun OwnPageView(
    key: String,
    innerPadding: PaddingValues,
    navController: NavController,
    viewModel: OwnPageViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playingId by viewModel.nowPlayingVideoId.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    LaunchedEffect(key) { viewModel.open(key) }
    LaunchedEffect(listState) {
        snapshotFlow { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to listState.layoutInfo.totalItemsCount }
            .collect { (last, all) -> if (all > 0 && last >= all - LOAD_AHEAD) viewModel.more() }
    }
    Column {
        OwnAppBar("", navController)
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding()),
            modifier = Modifier.fillMaxSize(),
        ) {
            state.page?.let { page ->
                item(key = "header") { Header(page, viewModel) }
                // By position: a playlist may hold a song twice.
                itemsIndexed(page.songs) { index, song ->
                    OwnSongRow(
                        song = song,
                        playingId = playingId,
                        navController = navController,
                        onPlay = { viewModel.play(index) },
                        index = index.takeIf { page.key.kind == ItemKind.Album },
                    )
                }
                items(page.albums, key = { it.key.toString() }) { OwnRow(OwnItem.Album(it), playingId, navController) {} }
            }
            item(key = "end") {
                val problem = state.problem
                when {
                    problem != null -> OwnProblem(problem) { viewModel.retry(key) }
                    state.loading -> CenterLoadingBox(Modifier.fillMaxWidth().padding(24.dp))
                    else -> EndOfPage()
                }
            }
        }
        VerticalScrollBar(scrollState = listState, modifier = Modifier.padding(bottom = DesktopMiniPlayerClearance))
    }
}

@Composable
private fun Header(
    page: OwnPage,
    viewModel: OwnPageViewModel,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
        if (page.cover != null) {
            AsyncImage(
                model = ownCoverText(page.cover, page.key),
                placeholder = rememberHolderPainter(),
                error = rememberHolderPainter(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(220.dp).clip(if (page.key.kind == ItemKind.Artist) CircleShape else RoundedCornerShape(8.dp)),
            )
        }
        Text(
            text = page.title,
            style = typo().titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(text = page.subtitle, style = typo().bodyMedium, textAlign = TextAlign.Center)
        if (page.songs.isNotEmpty() || page.albums.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                IconButton(onClick = { viewModel.playAll(shuffled = true) }, modifier = Modifier.size(56.dp)) {
                    Icon(SimpIcons.Shuffle, contentDescription = stringResource(Res.string.shuffle), modifier = Modifier.size(28.dp))
                }
                IconButton(onClick = { viewModel.playAll(shuffled = false) }, modifier = Modifier.size(56.dp)) {
                    Icon(SimpIcons.PlayCircle, contentDescription = stringResource(Res.string.play_all), modifier = Modifier.size(56.dp))
                }
                KeepPageButton(page)
            }
        }
    }
}

private const val LOAD_AHEAD = 20
