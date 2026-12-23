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
package org.simpmusic.fork.addons

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.simpmusic.fork.addons.check.ManifestLinks
import org.simpmusic.fork.addons.check.ManifestRefused
import org.simpmusic.fork.addons.parts.CopyParts
import org.simpmusic.fork.addons.parts.DashParts
import org.simpmusic.fork.addons.parts.HlsParts
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PartsTest {
    private fun CopyParts.names() = parts.map { it.url.removePrefix("https://cdn.example/") }

    private fun hls(text: String) = HlsParts(ManifestLinks()).list("https://cdn.example/a/list.m3u8", text)

    private fun dash(inner: String, id: String? = "r") = DashParts(ManifestLinks()).list(
        "https://cdn.example/a/list.mpd",
        "<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" mediaPresentationDuration=\"PT10S\"><Period><AdaptationSet>" +
            "<Representation id=\"other\" bandwidth=\"1\"><BaseURL>no</BaseURL></Representation>" +
            "<Representation id=\"r\" bandwidth=\"900\">$inner</Representation></AdaptationSet></Period></MPD>",
        id,
    )

    @Test
    fun `a playlist's parts, with ranges that follow on each other`() {
        val all = hls("#EXTM3U\n#EXT-X-MAP:URI=\"f.mp4\",BYTERANGE=\"700@0\"\n#EXTINF:4.5,\n#EXT-X-BYTERANGE:100@700\nf.mp4\n#EXTINF:4,\n#EXT-X-BYTERANGE:50\nf.mp4\n#EXTINF:1,\n/b.m4s\n#EXT-X-ENDLIST")
        assertTrue(all.hasInit)
        assertEquals(listOf("a/f.mp4", "a/f.mp4", "a/f.mp4", "b.m4s"), all.names())
        assertEquals(listOf<Pair<Long, Long?>>(0L to 700L, 700L to 100L, 800L to 50L, 0L to null), all.parts.map { it.offset to it.length })
        assertEquals(9.5, all.parts.sumOf { it.seconds }, 1e-9)
    }

    @Test
    fun `numbered parts of the chosen Representation`() {
        val all = dash("<SegmentTemplate media=\"\$RepresentationID\$/\$Number%03d\$.m4s?b=\$Bandwidth\$\" initialization=\"i.mp4\" duration=\"4000\" timescale=\"1000\" startNumber=\"0\"/>")
        assertEquals(listOf("a/i.mp4", "a/r/000.m4s?b=900", "a/r/001.m4s?b=900", "a/r/002.m4s?b=900"), all.names())
        assertEquals(listOf(0.0, 4.0, 4.0, 2.0), all.parts.map { it.seconds })
    }

    @Test
    fun `a timeline, with rows that repeat`() {
        val all = dash(
            "<SegmentTemplate media=\"t\$Time\$n\$Number\$\" initialization=\"i\" timescale=\"10\"><SegmentTimeline>" +
                "<S t=\"0\" d=\"20\" r=\"1\"/><S d=\"30\" r=\"-1\"/></SegmentTimeline></SegmentTemplate>",
        )
        assertEquals(listOf("a/i", "a/t0n1", "a/t20n2", "a/t40n3", "a/t70n4"), all.names())
    }

    @Test
    fun `a list, and one plain file`() {
        val list = dash("<SegmentList duration=\"5\"><Initialization range=\"0-99\"/><SegmentURL mediaRange=\"100-199\"/><SegmentURL media=\"x\"/></SegmentList>")
        assertEquals(listOf<Pair<Long, Long?>>(0L to 100L, 100L to 100L, 0L to null), list.parts.map { it.offset to it.length })
        val one = dash("<BaseURL>https://cdn.example/whole.mp4</BaseURL><SegmentBase indexRange=\"1-2\"/>")
        assertFalse(one.hasInit)
        assertEquals(listOf("whole.mp4"), one.names())
        assertTrue(one.parts.single().isWhole)
    }

    @Test
    fun `nothing on this machine is ever named`() {
        assertFailsWith<ManifestRefused> { hls("#EXTINF:4,\nhttps://127.0.0.1/x") }
        assertFailsWith<ManifestRefused> { dash("<BaseURL>https://localhost/x</BaseURL>") }
    }

    @Test
    fun `a manifest that turned into something else is an ordinary failure`() {
        val copy = AddonCopy(
            "1", "One", "one.example", "a", "https://cdn.example/list?sig=secret", emptyMap(), "UA",
            Transport.DASH, AudioFormat(), null, null, null, cached = false, verified = true, why = "",
        )
        for (text in listOf("Expired", "", "<html><p>Expired</html>")) {
            val http = OkHttpClient.Builder().addInterceptor(
                Interceptor {
                    Response.Builder().request(it.request()).protocol(Protocol.HTTP_1_1).code(200).message("").body(text.toResponseBody()).build()
                },
            ).build()
            val failure = assertFailsWith<IOException> { CopyParts.of(copy, http) }
            assertFalse("secret" in failure.toString())
        }
    }

    @Test
    fun `a sign-in stays with its host`() {
        val copy = AddonCopy(
            "1", "One", "one.example", "a", "https://cdn.example/list", mapOf("Authorization" to "secret", "Referer" to "x"), "UA",
            Transport.HLS, AudioFormat(), null, null, null, cached = false, verified = true, why = "",
        )
        assertEquals("secret", CopyParts.request(copy, "https://cdn.example/1").build().header("Authorization"))
        val other = CopyParts.request(copy, "https://else.example/1", 5, 10).build()
        assertNull(other.header("Authorization"))
        assertEquals(listOf<String?>("x", "UA", "bytes=5-14"), listOf("Referer", "User-Agent", "Range").map(other::header))
    }
}
