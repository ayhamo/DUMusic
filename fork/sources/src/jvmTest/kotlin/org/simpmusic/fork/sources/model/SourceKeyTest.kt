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
package org.simpmusic.fork.sources.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SourceKeyTest {
    @Test
    fun `any path survives the way through text`() {
        for (item in listOf("D:/Müsik/AC:DC/100%.flac", "a b/c?d#e&f=g", "日本語/🎵.mp3", "%2F", "x")) {
            val key = SourceKey("webdav-12ab", ItemKind.Song, item)
            assertEquals(key, SourceKey.parse(key.toString()), item)
            assertFalse('/' in key.toString())
        }
    }

    @Test
    fun `the text stays as it is, because databases keep it`() {
        assertEquals("own:song:device:C%3A%2Fa%20b.mp3", SourceKey("device", ItemKind.Song, "C:/a b.mp3").toString())
    }

    @Test
    fun `a YouTube id is never a key`() {
        for (id in listOf("dQw4w9WgXcQ", "own-song_01", "MPREb_abc", "")) assertFalse(SourceKey.isOwn(id), id)
        assertTrue(SourceKey("a", ItemKind.Song, "dQw4w9WgXcQ").toString().any { it !in "-_" && !it.isLetterOrDigit() })
    }

    @Test
    fun `damaged text is no key`() {
        for (text in listOf("own:song:a", "own:song:a:", "own:film:a:b", "own:song::b", "own:song:a:%2", "own:song:a:%zz", "own:song:a:b:c")) {
            assertNull(SourceKey.parse(text), text)
        }
    }
}
