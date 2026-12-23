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
package org.simpmusic.fork.spotifyapp.sync

import org.simpmusic.fork.spotify.sync.PlaylistPair
import org.simpmusic.fork.spotifyapp.NamedPlaylist
import org.simpmusic.fork.spotifyapp.PlaylistsToSync
import org.simpmusic.fork.spotifyapp.SyncChoice
import org.simpmusic.fork.spotifyapp.SyncForecast

/** What the sync will do with the chosen playlists: the same rule as its own, that one playlist of a name on each side is a pair. */
internal fun forecast(choice: SyncChoice, lists: PlaylistsToSync, pairs: List<PlaylistPair>): SyncForecast {
    val freeSpotify = lists.onSpotify.filter { list -> pairs.none { it.spotifyId == list.id } }
    val freeYouTube = lists.onYouTube.filter { list -> pairs.none { it.youtubeId == list.id } }
    val fromSpotify = freeSpotify.filter { choice.allPlaylists || it.id in choice.spotifyIds }
    val spotifyTwins = fromSpotify.associateWith { twin(it, freeSpotify, freeYouTube) }
    val taken = spotifyTwins.values.filterNotNull().toSet()
    val fromYouTube = (freeYouTube - taken).filter { choice.allPlaylists || it.id in choice.youtubeIds }
    val youtubeTwins = fromYouTube.associateWith { twin(it, freeYouTube, freeSpotify) }

    val known = pairs.filter { pair ->
        !pair.ended && pair.spotifyId != null && pair.youtubeId != null &&
            (choice.allPlaylists || pair.spotifyId in choice.spotifyIds || pair.youtubeId in choice.youtubeIds)
    }
    return SyncForecast(
        joined = known.map { it.name } + spotifyTwins.filterValues { it != null }.keys.names() + youtubeTwins.filterValues { it != null }.keys.names(),
        newOnYouTube = spotifyTwins.filterValues { it == null }.keys.names(),
        newOnSpotify = youtubeTwins.filterValues { it == null }.keys.names(),
    )
}

private fun twin(list: NamedPlaylist, here: List<NamedPlaylist>, there: List<NamedPlaylist>): NamedPlaylist? =
    if (here.count { it.name == list.name } == 1) there.singleOrNull { it.name == list.name } else null

private fun Collection<NamedPlaylist>.names() = map { it.name }
