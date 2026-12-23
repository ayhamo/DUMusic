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
package org.simpmusic.lyrics.fork

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PaxSenixTest {
    private val ttml = """<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="1.0" end="2.0">hey</p></div></body></tt>"""

    @Test
    fun theFileIsFoundInEveryShape() {
        val inJson = ttml.replace("\"", "\\\"")
        assertEquals(ttml, paxSenixTtml(ttml))
        assertEquals(ttml, paxSenixTtml("""{"cached_at":"2026-12-23","content":"$inJson"}"""))
        assertEquals(ttml, paxSenixTtml("""{"type":"Syllable","content":[{"timestamp":1}],"ttmlContent":"$inJson"}"""))
        assertEquals(ttml, paxSenixTtml("""{"ttml":"${inJson.replace("<", "&lt;").replace(">", "&gt;")}"}"""))
    }

    @Test
    fun anErrorHasNoFile() {
        assertNull(paxSenixTtml("""{"error":true,"message":"Track not found"}"""))
    }
}
