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
package org.simpmusic.fork.subsonic.api

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.subsonic.SubsonicServerTest
import org.simpmusic.fork.subsonic.model.ArtistInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DiscoveryApiTest : SubsonicServerTest() {
    @Test
    fun similarSongs() {
        val songs = asked("getSimilarSongs2", "id" to "s1", "count" to "25", answer = "similar_songs") {
            discovery.similarSongs("s1", 25)
        }
        assertEquals(listOf("s2"), songs.map { it.id })
    }

    @Test
    fun artistInfo() {
        val info = asked("getArtistInfo2", "id" to "ar1", "count" to "20", "includeNotPresent" to "false", answer = "artist_info") {
            discovery.artistInfo("ar1")
        }
        assertEquals("A French duo.", info.biography)
        assertEquals("Justice", info.similarArtists.single().name)
        assertNull(info.smallImageUrl)
    }

    @Test
    fun topSongs() {
        val songs = asked("getTopSongs", "artist" to "Daft Punk", "id" to "ar1", "count" to "10", answer = "top_songs") {
            discovery.topSongs("Daft Punk", "ar1", 10)
        }
        assertEquals(2, songs.size)
    }

    @Test
    fun `a server without such sources answers with nothing`() = runBlocking {
        repeat(3) { server.answer("ok") }
        assertEquals(emptyList(), client.discovery.similarSongs("s1"))
        assertEquals(emptyList(), client.discovery.topSongs("Daft Punk"))
        assertEquals(ArtistInfo(), client.discovery.artistInfo("ar1"))
    }
}
