/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.mediaservice.handler.PlaylistType
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.domain.mediaservice.player.MediaPlayerInterface
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QueueEndTest {
    private val order = listOf(5, 0, 4, 1, 2, 3)

    private fun player(
        playing: Int,
        shuffled: Boolean,
    ) = Proxy.newProxyInstance(
        MediaPlayerInterface::class.java.classLoader,
        arrayOf(MediaPlayerInterface::class.java),
    ) { _, method, args ->
        when (method.name) {
            "getCurrentMediaItemIndex" -> playing
            "getShuffleModeEnabled" -> shuffled
            "getUnshuffledIndex" -> order[args[0] as Int]
            else -> error("Unexpected call: ${method.name}")
        }
    } as MediaPlayerInterface

    /** The same song six times: only its place tells one from another. */
    private fun queue(
        type: PlaylistType,
        continuation: String?,
    ) = QueueData.Data(
        listTracks =
            List(6) {
                Track(
                    album = null,
                    artists = null,
                    duration = null,
                    durationSeconds = null,
                    isAvailable = true,
                    isExplicit = false,
                    likeStatus = null,
                    thumbnails = null,
                    title = "a",
                    videoId = "a",
                    videoType = null,
                    category = null,
                    feedbackTokens = null,
                    resultType = null,
                )
            },
        playlistType = type,
        continuation = continuation,
    )

    @Test
    fun `a radio waits for the end of the shuffled order`() {
        val playlist = queue(PlaylistType.PLAYLIST, continuation = null)
        assertFalse(playlist.isNearTheEnd(player(playing = 5, shuffled = true)))
        assertTrue(playlist.isNearTheEnd(player(playing = 2, shuffled = true)))
        assertFalse(queue(PlaylistType.RADIO, "next").isNearTheEnd(player(playing = 5, shuffled = true)))
        assertTrue(playlist.isNearTheEnd(player(playing = 4, shuffled = false)))
        assertFalse(playlist.isNearTheEnd(player(playing = 3, shuffled = false)))
    }

    @Test
    fun `a playlist's own next part still comes early`() {
        assertTrue(queue(PlaylistType.PLAYLIST, "next").isNearTheEnd(player(playing = 5, shuffled = true)))
        assertFalse(queue(PlaylistType.PLAYLIST, "next").isNearTheEnd(player(playing = 0, shuffled = true)))
    }
}
