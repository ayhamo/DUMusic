/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import com.maxrave.domain.fork.ForkLoudness
import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.sources.model.ItemKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OwnSongLoudnessTest {
    private val loud = song("loud").copy(replayGainDb = -13.0)
    private val server = TestLibrary().apply { albums["A"] = listOf(loud, song("plain")) }
    private val id = loud.key.toString()

    private val asked = OwnSongLoudness({ null }) { server }

    private fun loudness(id: String, kept: Boolean = false) =
        runBlocking { OwnSongLoudness({ key -> loud.takeIf { kept && it.key == key } }) { server }.loudnessDb(id) }

    @Test
    fun `a song's own gain is used, from its server or from what is kept here`() {
        assertEquals(ForkLoudness.ofReplayGain(-13.0), loudness(id))
        server.off = true
        assertNull(loudness(id))
        assertEquals(ForkLoudness.ofReplayGain(-13.0), loudness(id, kept = true))
    }

    @Test
    fun `what a server said once is known without asking again, but not that it was out of reach`() = runBlocking {
        server.off = true
        assertNull(asked.loudnessDb(id))
        server.off = false
        assertEquals(ForkLoudness.ofReplayGain(-13.0), asked.loudnessDb(id))
        server.off = true
        assertEquals(ForkLoudness.ofReplayGain(-13.0), asked.loudnessDb(id))
    }

    @Test
    fun `without a gain, or for another kind of id, nothing is known`() {
        assertNull(loudness(key(ItemKind.Song, "plain").toString()))
        assertNull(loudness(key(ItemKind.Album, "A").toString()))
        assertNull(loudness("dQw4w9WgXcQ"))
    }
}
