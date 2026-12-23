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
package com.maxrave.simpmusic.fork.own

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.maxrave.domain.data.entities.LocalPlaylistEntity
import com.maxrave.domain.data.model.browse.artist.ResultAlbum
import com.maxrave.domain.data.model.searchResult.albums.AlbumsResult
import com.maxrave.domain.data.model.searchResult.artists.ArtistsResult
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import com.maxrave.domain.utils.toSongEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.simpmusic.ui.component.ArtistFullWidthItems
import com.maxrave.simpmusic.ui.component.NowPlayingBottomSheet
import com.maxrave.simpmusic.ui.component.PlaylistFullWidthItems
import com.maxrave.simpmusic.ui.component.SongFullWidthItems
import com.maxrave.simpmusic.ui.theme.typo
import com.maxrave.simpmusic.viewModel.SharedViewModel
import org.koin.compose.koinInject
import org.simpmusic.fork.ownmusic.OwnItem
import org.simpmusic.fork.ownmusic.ownCoverText
import org.simpmusic.fork.ownmusic.toTrack
import org.simpmusic.fork.sources.model.SourceAlbum
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong

/** Any item as the app's own rows show such a thing. */
@Composable
internal fun OwnRow(
    item: OwnItem,
    playingId: String,
    navController: NavController,
    onPlay: () -> Unit,
) {
    val open = { navController.navigate(OwnPageDestination(item.key.toString())) }
    when (item) {
        is OwnItem.Song -> OwnSongRow(item.song, playingId, navController, onPlay)
        is OwnItem.Album -> PlaylistFullWidthItems(item.album.toResult(), onClickListener = open)
        is OwnItem.Artist -> ArtistFullWidthItems(
            ArtistsResult(
                artist = item.artist.name,
                browseId = item.key.toString(),
                category = "",
                radioId = "",
                resultType = "artist",
                shuffleId = "",
                thumbnails = picture(item.artist.cover, item.key),
            ),
            onClickListener = open,
        )
        is OwnItem.Playlist -> PlaylistFullWidthItems(
            LocalPlaylistEntity(title = item.playlist.name, thumbnail = ownCoverText(item.playlist.cover, item.key)),
            onClickListener = open,
        )
        is OwnItem.Station -> OwnTrackRow(item.station.toTrack(""), playingId, navController, onPlay)
        is OwnItem.Genre -> Text(
            text = item.genre.name,
            style = typo().titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 23.dp, vertical = 16.dp),
        )
    }
}

/** A song with its menu and the swipe that puts it in the queue. [index] shows its number in place of the cover, [onRemove] takes it off its playlist. */
@Composable
internal fun OwnSongRow(
    song: SourceSong,
    playingId: String,
    navController: NavController,
    onPlay: () -> Unit,
    index: Int? = null,
    onRemove: (() -> Unit)? = null,
) = OwnTrackRow(remember(song) { song.toTrack() }, playingId, navController, onPlay, index, onRemove)

@Composable
private fun OwnTrackRow(
    track: Track,
    playingId: String,
    navController: NavController,
    onPlay: () -> Unit,
    index: Int? = null,
    onRemove: (() -> Unit)? = null,
    sharedViewModel: SharedViewModel = koinInject(),
) {
    var menu by remember { mutableStateOf(false) }
    SongFullWidthItems(
        track = track,
        index = index,
        isPlaying = playingId == track.videoId,
        onMoreClickListener = { menu = true },
        onClickListener = { onPlay() },
        onAddToQueue = { sharedViewModel.addListToQueue(arrayListOf(track)) },
        modifier = Modifier.fillMaxWidth(),
    )
    if (menu) {
        NowPlayingBottomSheet(onDismiss = { menu = false }, navController = navController, song = track.toSongEntity(), onDelete = onRemove)
    }
}

/** The album for a card. */
internal fun SourceAlbum.toCard() =
    ResultAlbum(browseId = key.toString(), isExplicit = false, thumbnails = picture(cover, key), title = name, year = year?.toString().orEmpty())

private fun SourceAlbum.toResult() =
    AlbumsResult(
        artists = artists.map { Artist(id = it.key?.toString(), name = it.name) },
        browseId = key.toString(),
        category = "",
        duration = "",
        isExplicit = false,
        resultType = "album",
        thumbnails = picture(cover, key),
        title = name,
        type = "",
        year = year?.toString().orEmpty(),
    )

private fun picture(
    cover: SourceKey?,
    item: SourceKey,
) = listOf(Thumbnail(height = 544, url = ownCoverText(cover, item), width = 544))
