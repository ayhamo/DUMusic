/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.sync

import org.simpmusic.fork.spotify.sync.PlaylistPair
import org.simpmusic.fork.spotifyapp.NamedPlaylist
import org.simpmusic.fork.spotifyapp.PlaylistsToSync
import org.simpmusic.fork.spotifyapp.SyncChoice
import org.simpmusic.fork.spotifyapp.SyncForecast

/** What the sync will do with the chosen playlists: the same rule as its own, that one playlist of a name on each side is a pair. */
internal fun forecast(choice: SyncChoice, lists: PlaylistsToSync, pairs: List<PlaylistPair>): SyncForecast {
    fun isWanted(list: NamedPlaylist) = (choice.allPlaylists && list.own) || list.id in choice.spotifyIds
    val shared = lists.onSpotify.filterNot { it.own }.map { it.id }.toSet()
    val freeSpotify = lists.onSpotify.filter { list -> pairs.none { it.spotifyId == list.id } && (!choice.allPlaylists || isWanted(list)) }
    val freeYouTube = lists.onYouTube.filter { list -> pairs.none { it.youtubeId == list.id } }
    val fromSpotify = freeSpotify.filter(::isWanted)
    val spotifyTwins = fromSpotify.associateWith { twin(it, freeSpotify, freeYouTube) }
    val taken = spotifyTwins.values.filterNotNull().toSet()
    val fromYouTube = (freeYouTube - taken).filter { choice.allPlaylists || it.id in choice.youtubeIds }
    val youtubeTwins = fromYouTube.associateWith { twin(it, freeYouTube, freeSpotify) }

    val known = pairs.filter { pair ->
        !pair.ended && pair.spotifyId != null && pair.youtubeId != null &&
            ((choice.allPlaylists && pair.spotifyId !in shared) || pair.spotifyId in choice.spotifyIds || pair.youtubeId in choice.youtubeIds)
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
