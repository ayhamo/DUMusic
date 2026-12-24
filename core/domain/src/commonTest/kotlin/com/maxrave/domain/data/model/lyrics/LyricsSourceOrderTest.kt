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

package com.maxrave.domain.data.model.lyrics

import com.maxrave.domain.data.model.lyrics.LyricsSource.BETTER_LYRICS
import com.maxrave.domain.data.model.lyrics.LyricsSource.KUGOU
import com.maxrave.domain.data.model.lyrics.LyricsSource.LRCLIB
import com.maxrave.domain.data.model.lyrics.LyricsSource.LRC_RED
import com.maxrave.domain.data.model.lyrics.LyricsSource.MUSIXMATCH // fork
import com.maxrave.domain.data.model.lyrics.LyricsSource.NETEASE
import com.maxrave.domain.data.model.lyrics.LyricsSource.OWN // fork
import com.maxrave.domain.data.model.lyrics.LyricsSource.PAXSENIX // fork
import com.maxrave.domain.data.model.lyrics.LyricsSource.SIMPMUSIC
import com.maxrave.domain.data.model.lyrics.LyricsSource.SPOTIFY
import com.maxrave.domain.data.model.lyrics.LyricsSource.YOUTUBE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LyricsSourceOrderTest {
    private fun List<LyricsSourceSetting>.enabled(source: LyricsSource) = first { it.source == source }.enabled

    @Test
    fun aStoredChoiceOfSimpMusicGoesOnTop() = assertEquals(listOf(OWN, SIMPMUSIC), LyricsSourceOrder.read(null, "simpmusic", spotifyOn = false).take(2).map { it.source }) // fork

    @Test
    fun aNewUsersList() { // fork
        val default = LyricsSourceOrder.read(null, null, spotifyOn = false)
        val on = listOf(OWN, LRC_RED, BETTER_LYRICS, PAXSENIX, MUSIXMATCH, LRCLIB, SIMPMUSIC)
        assertEquals(on, default.filter { it.enabled }.map { it.source })
        assertEquals(on + listOf(SPOTIFY, YOUTUBE, KUGOU, NETEASE), default.map { it.source })
    }

    @Test
    fun theOldMainProviderStaysOnTop() {

        val youtube = LyricsSourceOrder.read("", "youtube", spotifyOn = true)
        assertEquals(listOf(OWN, YOUTUBE), youtube.take(2).map { it.source }) // fork
        assertTrue(youtube.enabled(YOUTUBE))
        assertTrue(youtube.enabled(SPOTIFY))
    }

    @Test
    fun aSavedListComesBackAsItWas() {
        val saved =
            listOf(KUGOU, LRCLIB, YOUTUBE, PAXSENIX, SIMPMUSIC, BETTER_LYRICS, SPOTIFY, LRC_RED, NETEASE, MUSIXMATCH, OWN) // fork
                .map { LyricsSourceSetting(it, enabled = it != LRCLIB) }
        assertEquals(saved, LyricsSourceOrder.read(LyricsSourceOrder.write(saved), "lrclib", spotifyOn = true))
        assertEquals("youtube", LyricsSourceOrder.mainProvider(saved))
    }

    @Test
    fun unknownNamesGoAndMissingSourcesJoinAtTheBottom() {
        val list = LyricsSourceOrder.read("gone:1,lrclib:0,lrclib:1,simpmusic:1", "simpmusic", spotifyOn = false)
        assertEquals(listOf(OWN, LRCLIB, SIMPMUSIC), list.take(3).map { it.source }) // fork
        assertFalse(list.enabled(LRCLIB))
        assertEquals(LyricsSource.entries.size, list.size)
        assertFalse(list.enabled(KUGOU)) // fork
        assertFalse(list.enabled(YOUTUBE))
    }

    @Test
    fun noMainProviderWhenAllFourAreOff() {
        assertNull(LyricsSourceOrder.mainProvider(listOf(LyricsSourceSetting(SIMPMUSIC, false), LyricsSourceSetting(KUGOU, true))))
    }
}
