/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.mediaservice.handler.PlaylistType
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.domain.mediaservice.player.MediaPlayerInterface

/**
 * Whether fewer than three songs are left to play. With shuffle on the place in the playlist says nothing about that, so
 * the place in the shuffled order counts, found by position: a song can be in the queue twice.
 *
 * A playlist with parts still to come also asks near the end of its own order, so shuffle gets them early.
 */
internal fun QueueData.Data.isNearTheEnd(player: MediaPlayerInterface): Boolean {
    val playing = player.currentMediaItemIndex
    val inOrder = if (player.shuffleModeEnabled) listTracks.indices.indexOfFirst { player.getUnshuffledIndex(it) == playing } else playing
    if (inOrder >= 0 && fewLeft(inOrder)) return true
    return continuation != null && playlistType != PlaylistType.RADIO && fewLeft(playing)
}

private fun QueueData.Data.fewLeft(place: Int) = listTracks.size - place in 0..2
