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
