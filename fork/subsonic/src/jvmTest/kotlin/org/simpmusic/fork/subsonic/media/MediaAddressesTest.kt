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
package org.simpmusic.fork.subsonic.media

import org.simpmusic.fork.subsonic.SubsonicClient
import org.simpmusic.fork.subsonic.address.ServerAddress
import org.simpmusic.fork.subsonic.auth.Credentials
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaAddressesTest {
    private fun media(address: String, credentials: Credentials = Credentials.Password("ayla", "not-a-real-password")) =
        SubsonicClient(ServerAddress.of(address), credentials).media

    private val media = media("https://music.example.test/navidrome")
    private val base = "https://music.example.test/navidrome/rest"

    @Test
    fun `songs as they are, or converted`() {
        assertEquals("$base/stream?id=s1&format=raw", media.stream("s1"))
        assertEquals("$base/stream?id=s1&format=opus&maxBitRate=128", media.stream("s1", StreamQuality.Converted("opus", 128)))
        assertEquals("$base/stream?id=s1&maxBitRate=192", media.stream("s1", StreamQuality.Converted(null, 192)))
    }

    @Test
    fun covers() {
        assertEquals("$base/getCoverArt?id=al-1_65f1&size=600", media.cover("al-1_65f1", 600))
        assertEquals("$base/getCoverArt?id=al-1_65f1", media.cover("al-1_65f1"))
    }

    @Test
    fun `the login is added once`() {
        val signed = media.withLogin(media.stream("s1"))
        assertTrue("&u=ayla&t=" in signed)
        assertEquals(signed, media.withLogin(signed))
        val withKey = media("https://music.example.test", Credentials.ApiKey("k-123"))
        assertTrue("apiKey=k-123" in withKey.withLogin(withKey.cover("al-1")))
    }

    @Test
    fun `the login goes only to this server's own path`() {
        listOf(
            "https://music.example.test/other/rest/stream?id=1", // another app behind the same host
            "https://elsewhere.test/navidrome/rest/stream?id=1",
            "http://music.example.test/navidrome/rest/stream?id=1", // in the clear
            "https://music.example.test:8443/navidrome/rest/stream?id=1",
            "https://music.example.test/navidrome/rest/../../other/stream?id=1",
            "https://music.example.test/navidrome/rest/%2e%2e/%2e%2e/other/stream?id=1",
            "not a url",
        ).forEach { assertEquals(it, media.withLogin(it)) }
    }

    @Test
    fun `one key for one file, whatever the login`() {
        val url = media.stream("s1")
        val other = media("https://music.example.test/navidrome", Credentials.Password("bo", "another"))
        assertNotEquals(media.withLogin(url), media.withLogin(url), "the login changes every time")
        val keys = listOf(url, media.withLogin(url), media.withLogin(url), other.withLogin(url)).map(media::cacheKey)
        assertEquals(setOf<String?>("subsonic:music.example.test:443/navidrome/rest/stream?format=raw&id=s1"), keys.toSet())
    }

    @Test
    fun `another quality, size or song is another key`() {
        val urls = listOf(
            media.stream("s1"), media.stream("s2"), media.stream("s1", StreamQuality.Converted("opus", 128)),
            media.stream("s1", StreamQuality.Converted("opus", 96)), media.cover("s1"), media.cover("s1", 600),
        )
        assertEquals(urls.size, urls.map(media::cacheKey).toSet().size)
        assertNull(media.cacheKey("https://i.ytimg.com/vi/x/default.jpg"))
    }
}
