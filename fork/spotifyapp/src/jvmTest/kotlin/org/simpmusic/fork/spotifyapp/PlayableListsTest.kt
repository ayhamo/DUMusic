/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import org.simpmusic.fork.spotify.http.SpotifyHttp
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.match.YouTubeSearch
import org.simpmusic.fork.spotify.model.YouTubeArtist
import org.simpmusic.fork.spotify.model.YouTubeSong
import org.simpmusic.fork.spotify.web.MadeForYou
import org.simpmusic.fork.spotify.web.SpotifyLibrary
import org.simpmusic.fork.spotify.web.WebPlayer
import org.simpmusic.fork.spotifyapp.lists.PlayableLists
import org.simpmusic.fork.spotifyapp.signin.SavedWebSignIn
import org.simpmusic.fork.spotifyapp.store.SavedMatches
import kotlin.test.Test
import kotlin.test.assertEquals

class PlayableListsTest {
    private fun song(id: String) = YouTubeSong(id, "Song $id", listOf(YouTubeArtist("Artist", "c")), 200_000)

    /** The rows of the correction sheet are told apart by their video id. */
    @Test
    fun `a search shows each song once`() = withDatabase { database, _ ->
        SpotifyHttp().use { http ->
            val player = WebPlayer(http, SavedWebSignIn(TestSettings().manager, { error("not asked") }, { error("not asked") }))
            val library = SpotifyLibrary(player)
            val youtube = YouTubeSearch { listOf(song("a"), song("b"), song("a")) }
            val lists = PlayableLists(library, MadeForYou(player, library), SongMatcher(SavedMatches(database), youtube), youtube) { _, _ -> }
            assertEquals(listOf("a", "b"), lists.search("song").map { it.videoId })
        }
    }
}
